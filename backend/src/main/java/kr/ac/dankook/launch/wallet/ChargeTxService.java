package kr.ac.dankook.launch.wallet;

import java.time.OffsetDateTime;
import java.util.Map;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChargeTxService {
  private final IdempotencyService keys;
  private final WalletService wallets;
  private final PaymentService payments;
  private final LedgerService ledger;
  private final NamedParameterJdbcTemplate jdbc;
  public ChargeTxService(IdempotencyService keys,WalletService wallets,PaymentService payments,LedgerService ledger,NamedParameterJdbcTemplate jdbc) {
    this.keys=keys; this.wallets=wallets; this.payments=payments; this.ledger=ledger; this.jdbc=jdbc;
  }
  public record ChargeResult(long paymentId,long amount,long balance,OffsetDateTime chargedAt,boolean replay) {}
  @Transactional
  public ChargeResult charge(long memberId,long amount,String key) {
    var prev=keys.acquire(key,memberId,RequestAction.CHARGE);
    if(prev.isPresent()) {
      var saved=prev.get();
      if(!saved.succeeded()) {
        try { throw new BusinessException(WalletErrorCode.valueOf(saved.resultType())); }
        catch(IllegalArgumentException e) { throw new BusinessException(CommonErrorCode.valueOf(saved.resultType())); }
      }
      return result(memberId,saved.resultId(),true);
    }
    long paymentId=payments.create(memberId,PaymentType.CHARGE,amount,null,null);
    ledger.move(TransferType.CHARGE,null,wallets.memberWalletId(memberId),amount,TransferCause.payment(paymentId));
    keys.succeed(key,"PAYMENT",paymentId);
    return result(memberId,paymentId,false);
  }
  private ChargeResult result(long memberId,long paymentId,boolean replay) {
    return jdbc.queryForObject("SELECT amount,paid_at FROM payment WHERE payment_id=:id AND member_id=:member AND type='CHARGE'",Map.of("id",paymentId,"member",memberId),
      (rs,i)->new ChargeResult(paymentId,rs.getLong("amount"),wallets.balanceOf(wallets.memberWalletId(memberId)),rs.getObject("paid_at",OffsetDateTime.class),replay));
  }
}
