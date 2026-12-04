package kr.ac.dankook.launch.wallet;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.time.*;
import java.util.*;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

class WalletQueryIntegrationTest extends IntegrationTestSupport {
  @Autowired WalletQueries queries;
  @Autowired WalletService wallets;
  @Autowired PaymentService payments;
  @Autowired LedgerService ledger;
  @Autowired ChargeFacade charges;
  @Autowired @Qualifier("refundServiceImpl") RefundService refunds;
  LocalDate from=LocalDate.of(2000,1,1),to=LocalDate.of(2099,12,31);
  long member() {
    return tx.execute(s->{long id=jdbc.queryForObject("INSERT INTO member(email,password_hash,name,privacy_consent_at) VALUES (:e,'x','조회 테스트',clock_timestamp()) RETURNING member_id",Map.of("e",UUID.randomUUID()+"@test.local"),Long.class);wallets.createMemberWallet(id);return id;});
  }
  long project() {
    long team=jdbc.queryForObject("INSERT INTO team(name) VALUES ('지갑 테스트팀') RETURNING team_id",Map.of(),Long.class);
    return jdbc.queryForObject("INSERT INTO project(team_id,name,tagline,category,image_url,video_url,problem_description,progress_stage,goal_amount,start_at,end_at,release_due_date,benefit_policy) VALUES (:team,'원장 조회 프로젝트','소개','DIGITAL','https://test/a','https://test/v','설명','베타',10000,clock_timestamp(),clock_timestamp()+interval '1 day',CURRENT_DATE+30,'CUMULATIVE') RETURNING project_id",Map.of("team",team),Long.class);
  }
  long regFee(long member,long project) {
    return tx.execute(s->{long p=payments.create(member,PaymentType.REG_FEE,10000,project,null);ledger.move(TransferType.REG_FEE,wallets.memberWalletId(member),wallets.platformWalletId(),10000,TransferCause.payment(p));return p;});
  }
  LoginMember login(long me,String role) {return new LoginMember(me,"c@test.local","테스트",role,"x");}
  @Test void C06_filterAndPaginationPreserveRunningBalanceAndExcludeOtherMembers() throws Exception {
    long me=member(),other=member();
    charges.charge(me,30000,UUID.randomUUID().toString());
    regFee(me,project());
    charges.charge(me,5000,UUID.randomUUID().toString());
    charges.charge(other,100000,UUID.randomUUID().toString());
    var page=queries.transfers(me,TransferType.CHARGE,from,to,0,1);
    assertThat(page.totalElements()).isEqualTo(2); assertThat(page.totalPages()).isEqualTo(2);
    assertThat(page.content().getFirst().balanceAfter()).isEqualTo(25000);
    assertThat(queries.transfers(me,TransferType.REG_FEE,from,to,0,20).content().getFirst().balanceAfter()).isEqualTo(20000);
    assertThat(queries.transfers(me,null,from,to,0,20).content()).hasSize(3);
    mvc.perform(get("/api/me/wallet/transfers").with(user(login(me,"USER"))).param("type","CHARGE")).andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(2)).andExpect(jsonPath("$.content[0].balanceAfter").value(25000));
    mvc.perform(get("/api/me/wallet/transfers")).andExpect(status().isUnauthorized());
    assertIntegrity();
  }
  @Test void C06_seoulDateBoundsAreInclusiveAndInvalidFiltersAreRejected() {
    var p=WalletQueries.DateRange.resolve(LocalDate.of(2026,12,1),LocalDate.of(2026,12,1),false).params(null,0,20);
    assertThat(p.getValue("fromTs")).isEqualTo(OffsetDateTime.parse("2026-12-01T00:00:00+09:00"));
    assertThat(p.getValue("toTs")).isEqualTo(OffsetDateTime.parse("2026-12-02T00:00:00+09:00"));
    assertThatThrownBy(()->queries.transfers(1,null,to,from,0,20)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(()->queries.transfers(1,null,from,to,-1,20)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(()->queries.transfers(1,TransferType.FEE,from,to,0,20)).isInstanceOf(BusinessException.class);
  }
  @Test void C07_registrationRefundAndSettlementFeesMatchPlatformBalance() throws Exception {
    var before=queries.revenue(null,from,to,0,100);
    long me=member();charges.charge(me,50000,UUID.randomUUID().toString());
    long fee1=regFee(me,project());regFee(me,project());
    tx.executeWithoutResult(s->refunds.refundImmediately(fee1,RefundReason.REVIEW_REJECTED));
    long project=project();
    tx.executeWithoutResult(s->{
      long projectWallet=wallets.createProjectWallet(project);
      long pledge=jdbc.queryForObject("INSERT INTO pledge(member_id,project_id,amount) VALUES (:m,:p,10000) RETURNING pledge_id",Map.of("m",me,"p",project),Long.class);
      long payment=payments.create(me,PaymentType.PLEDGE,10000,null,pledge);
      ledger.move(TransferType.PLEDGE,wallets.memberWalletId(me),projectWallet,10000,TransferCause.payment(payment));
      jdbc.update("UPDATE project SET status='SUCCEEDED',confirmed_amount=10000,judged_at=clock_timestamp() WHERE project_id=:p",Map.of("p",project));
      long st=jdbc.queryForObject("INSERT INTO settlement(project_id,recipient_member_id,gross_amount,fee_amount,net_amount) VALUES (:p,:m,10000,600,9400) RETURNING settlement_id",Map.of("p",project,"m",me),Long.class);
      jdbc.update("INSERT INTO settlement_item(settlement_id,payment_id,included_amount) VALUES (:s,:p,10000)",Map.of("s",st,"p",payment));
      ledger.moveAll(List.of(new TransferCommand(TransferType.FEE,projectWallet,wallets.platformWalletId(),600,TransferCause.settlement(st)),new TransferCommand(TransferType.PAYOUT,projectWallet,wallets.memberWalletId(me),9400,TransferCause.settlement(st))));
      jdbc.update("UPDATE settlement SET status='PAID',paid_at=clock_timestamp() WHERE settlement_id=:s",Map.of("s",st));
    });
    var after=queries.revenue(null,from,to,0,100);
    assertThat(after.regFee()-before.regFee()).isEqualTo(20000);
    assertThat(after.regFeeRefund()-before.regFeeRefund()).isEqualTo(10000);
    assertThat(after.successFee()-before.successFee()).isEqualTo(600);
    assertThat(after.allTimeNet()-before.allTimeNet()).isEqualTo(10600);
    assertThat(after.consistent()).isTrue();
    assertThat(queries.revenue(TransferType.FEE,from,to,0,20).items().content()).allMatch(r->r.type().equals("FEE"));
    assertIntegrity();
  }
  @Test void C07_revenueApiIsAdminOnlyAndValidatesQuery() throws Exception {
    long me=member();
    mvc.perform(get("/api/admin/revenue").with(user(login(me,"USER")))).andExpect(status().isForbidden());
    mvc.perform(get("/api/admin/revenue")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/admin/revenue").with(user(login(me,"ADMIN")))).andExpect(status().isOk()).andExpect(jsonPath("$.consistent").value(true)).andExpect(jsonPath("$.items.content").isArray());
    mvc.perform(get("/api/admin/revenue").with(user(login(me,"ADMIN"))).param("type","CHARGE")).andExpect(status().isBadRequest());
    mvc.perform(get("/api/me/wallet/transfers").with(user(login(me,"USER"))).param("from","invalid")).andExpect(status().isBadRequest());
  }
  @Test void C03_settlementBatchRollsBackFeeWhenPayoutFails() throws Exception {
    long me=member(),project=project();
    charges.charge(me,30000,UUID.randomUUID().toString());
    long settlement=tx.execute(s->{
      long w=wallets.createProjectWallet(project);
      long pledge=jdbc.queryForObject("INSERT INTO pledge(member_id,project_id,amount) VALUES (:m,:p,10000) RETURNING pledge_id",Map.of("m",me,"p",project),Long.class);
      long payment=payments.create(me,PaymentType.PLEDGE,10000,null,pledge);
      ledger.move(TransferType.PLEDGE,wallets.memberWalletId(me),w,10000,TransferCause.payment(payment));
      jdbc.update("UPDATE project SET status='SUCCEEDED',confirmed_amount=10000,judged_at=clock_timestamp() WHERE project_id=:p",Map.of("p",project));
      long st=jdbc.queryForObject("INSERT INTO settlement(project_id,recipient_member_id,gross_amount,fee_amount,net_amount) VALUES (:p,:m,10000,600,9400) RETURNING settlement_id",Map.of("p",project,"m",me),Long.class);
      jdbc.update("INSERT INTO settlement_item(settlement_id,payment_id,included_amount) VALUES (:s,:p,10000)",Map.of("s",st,"p",payment));
      return st;
    });
    long platform=wallets.platformWalletId(),projectWallet=wallets.projectWalletId(project),before=wallets.balanceOf(platform);
    assertThatThrownBy(()->tx.execute(s->ledger.moveAll(List.of(
      new TransferCommand(TransferType.FEE,projectWallet,platform,600,TransferCause.settlement(settlement)),
      new TransferCommand(TransferType.PAYOUT,projectWallet,wallets.memberWalletId(me),9401,TransferCause.settlement(settlement)))))).isInstanceOf(BusinessException.class);
    assertThat(wallets.balanceOf(platform)).isEqualTo(before);
    assertThat(wallets.balanceOf(projectWallet)).isEqualTo(10000);
    assertThat(count("SELECT count(*) FROM transfer WHERE settlement_id=:s",Map.of("s",settlement))).isZero();
    assertIntegrity();
  }
}
