package kr.ac.dankook.launch.wallet;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.util.*;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.support.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

class WalletIntegrationTest extends IntegrationTestSupport {
  @Autowired WalletService wallets;
  @Autowired PaymentService payments;
  @Autowired LedgerService ledger;
  @Autowired IdempotencyService keys;
  @Autowired ChargeFacade charges;

  long member() {
    return tx.execute(s->{
      long id=jdbc.queryForObject("INSERT INTO member(email,password_hash,name,privacy_consent_at) VALUES (:e,'x','지갑 테스트',clock_timestamp()) RETURNING member_id",Map.of("e",UUID.randomUUID()+"@test.local"),Long.class);
      wallets.createMemberWallet(id); return id;
    });
  }
  LoginMember login(long id) { return new LoginMember(id,"c@test.local","지갑 테스트","USER","x"); }
  String key() { return UUID.randomUUID().toString(); }
  // 원장 원시 연산 테스트의 원인 FK. 상위 후원/환불 워크플로는 각 담당 통합 테스트에서 검증한다.
  long cause(long member,long amount) { return payments.create(member,PaymentType.CHARGE,amount,null,null); }
  void move(long member,long from,long to,long amount) {
    tx.executeWithoutResult(s->ledger.move(TransferType.PLEDGE,from,to,amount,TransferCause.payment(cause(member,amount))));
  }
  @Test void C01_memberWalletIsUniqueAndMissingWalletFails() {
    long me=member();
    assertThatThrownBy(()->tx.execute(s->wallets.createMemberWallet(me))).isInstanceOf(DataAccessException.class);
    assertThatThrownBy(()->wallets.memberWalletId(Long.MAX_VALUE)).isInstanceOf(IllegalStateException.class);
  }
  @Test void TS05_sameKeyConcurrentAndSequentialChargeOnlyOnce() throws Exception {
    long me=member(); String key=key();
    var results=Concurrency.run(2,i->()->charges.charge(me,30000,key));
    assertThat(results).allMatch(Concurrency.Result::ok);
    assertThat(results.stream().filter(r->r.value().replay()).count()).isEqualTo(1);
    assertThat(charges.charge(me,30000,key).replay()).isTrue();
    assertThat(wallets.balanceOf(wallets.memberWalletId(me))).isEqualTo(30000);
    assertThat(count("SELECT count(*) FROM payment WHERE member_id=:m",Map.of("m",me))).isEqualTo(1);
    assertThat(count("SELECT count(*) FROM transfer WHERE to_wallet_id=:w",Map.of("w",wallets.memberWalletId(me)))).isEqualTo(1);
    assertIntegrity();
  }
  @Test void C05_failureReplayAndForeignKeyDoNotOverwriteSuccess() {
    long me=member(),other=member(); String key=key();
    assertThatThrownBy(()->charges.charge(me,999,key)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(()->charges.charge(me,1000,key)).isInstanceOf(BusinessException.class);
    assertThat(wallets.balanceOf(wallets.memberWalletId(me))).isZero();
    String success=key(); long payment=charges.charge(me,1000,success).paymentId();
    assertThatThrownBy(()->charges.charge(other,1000,success)).isInstanceOf(BusinessException.class);
    keys.recordFailure(success,other,RequestAction.CHARGE,"INVALID_INPUT");
    assertThat(charges.charge(me,1000,success).paymentId()).isEqualTo(payment);
    assertThatThrownBy(()->tx.execute(s->keys.acquire(success,me,RequestAction.PLEDGE))).isInstanceOf(BusinessException.class);
  }
  @Test void C04_concurrentWithdrawalsCannotMakeBalanceNegative() throws Exception {
    long me=member(),other=member(); charges.charge(me,10000,key());
    long from=wallets.memberWalletId(me),to=wallets.memberWalletId(other);
    var results=Concurrency.run(10,i->()->{move(me,from,to,3000);return true;});
    assertThat(results.stream().filter(Concurrency.Result::ok).count()).isEqualTo(3);
    assertThat(results.stream().filter(r->!r.ok()).map(Concurrency.Result::error)).allMatch(e->e instanceof BusinessException && ((BusinessException)e).code()==WalletErrorCode.INSUFFICIENT_BALANCE);
    assertThat(wallets.balanceOf(from)).isEqualTo(1000);
    assertThat(wallets.balanceOf(to)).isEqualTo(9000);
    assertThat(count("SELECT count(*) FROM payment WHERE member_id=:m",Map.of("m",me))).isEqualTo(4);
    assertIntegrity();
  }
  @Test void C03_crossTransfersDoNotDeadlockAndPreserveSum() throws Exception {
    long a=member(),b=member(); charges.charge(a,100000,key()); charges.charge(b,100000,key());
    long x=wallets.memberWalletId(a),y=wallets.memberWalletId(b);
    var results=Concurrency.run(2,i->()->{for(int n=0;n<50;n++) move(i==0?a:b,i==0?x:y,i==0?y:x,1000);return true;});
    assertThat(results).allMatch(Concurrency.Result::ok);
    assertThat(wallets.balanceOf(x)).isEqualTo(100000); assertThat(wallets.balanceOf(y)).isEqualTo(100000);
    assertIntegrity();
  }
  @Test void TS02_insufficientAndBatchFailureRollBackEveryMovement() throws Exception {
    long a=member(),b=member(); charges.charge(a,1000,key());
    long x=wallets.memberWalletId(a),y=wallets.memberWalletId(b);
    assertThatThrownBy(()->move(a,x,y,2000)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(()->tx.execute(s->{
      long p1=cause(a,1000),p2=cause(a,1000);
      return ledger.moveAll(List.of(new TransferCommand(TransferType.PLEDGE,x,y,1000,TransferCause.payment(p1)),new TransferCommand(TransferType.PLEDGE,x,y,1000,TransferCause.payment(p2))));
    })).isInstanceOf(BusinessException.class);
    assertThat(wallets.balanceOf(x)).isEqualTo(1000); assertThat(wallets.balanceOf(y)).isZero();
    assertThat(count("SELECT count(*) FROM payment WHERE member_id=:m",Map.of("m",a))).isEqualTo(1);
    assertIntegrity();
  }
  @Test void C03_ledgerCannotBeUpdatedOrDeleted() {
    long me=member(); long payment=charges.charge(me,1000,key()).paymentId();
    assertThatThrownBy(()->jdbc.update("UPDATE transfer SET amount=2000 WHERE payment_id=:p",Map.of("p",payment))).isInstanceOf(DataAccessException.class);
    assertThatThrownBy(()->jdbc.update("DELETE FROM transfer WHERE payment_id=:p",Map.of("p",payment))).isInstanceOf(DataAccessException.class);
  }
  @Test void C02_chargeApiContractValidationAndAuthentication() throws Exception {
    long me=member(); var auth=user(login(me)); String key=key();
    mvc.perform(get("/api/me/wallet")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/me/wallet").with(auth)).andExpect(status().isOk()).andExpect(jsonPath("$.balance").value(0));
    mvc.perform(post("/api/me/wallet/charges").with(auth).with(csrf()).contentType("application/json").content("{\"amount\":30000}").header("Idempotency-Key",key)).andExpect(status().isCreated()).andExpect(jsonPath("$.balance").value(30000)).andExpect(jsonPath("$.replay").value(false)).andExpect(jsonPath("$.chargedAt").exists());
    mvc.perform(post("/api/me/wallet/charges").with(auth).with(csrf()).contentType("application/json").content("{\"amount\":30000}").header("Idempotency-Key",key)).andExpect(status().isOk()).andExpect(jsonPath("$.replay").value(true));
    for(int amount:new int[]{999,500001}) mvc.perform(post("/api/me/wallet/charges").with(auth).with(csrf()).contentType("application/json").content("{\"amount\":"+amount+"}").header("Idempotency-Key",key())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CHARGE_OUT_OF_RANGE"));
    mvc.perform(post("/api/me/wallet/charges").with(auth).with(csrf()).contentType("application/json").content("{\"amount\":1000}")).andExpect(status().isBadRequest());
    mvc.perform(post("/api/me/wallet/charges").with(auth).with(csrf()).contentType("application/json").content("{\"amount\":1000.5}").header("Idempotency-Key",key())).andExpect(status().isBadRequest());
    mvc.perform(post("/api/me/wallet/charges").with(auth).contentType("application/json").content("{\"amount\":1000}").header("Idempotency-Key",key())).andExpect(status().isForbidden());
    assertIntegrity();
  }
}
