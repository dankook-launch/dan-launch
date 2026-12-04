package kr.ac.dankook.launch.wallet;

import java.util.*;
import kr.ac.dankook.launch.common.code.TransferType;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.*;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class LedgerServiceImpl implements LedgerService {
  private final NamedParameterJdbcTemplate jdbc;
  public LedgerServiceImpl(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
  @Transactional(propagation = Propagation.MANDATORY)
  public long move(TransferType type, Long from, long to, long amount, TransferCause cause) {
    return moveAll(List.of(new TransferCommand(type,from,to,amount,cause))).getFirst();
  }
  @Transactional(propagation = Propagation.MANDATORY)
  public List<Long> moveAll(List<TransferCommand> commands) {
    Objects.requireNonNull(commands);
    commands.forEach(this::validate);
    if (commands.isEmpty()) return List.of();
    var ids=new TreeSet<Long>();
    for (var c:commands) { if(c.fromWalletId()!=null) ids.add(c.fromWalletId()); ids.add(c.toWalletId()); }
    var locked=jdbc.queryForList("SELECT wallet_id FROM wallet WHERE wallet_id IN (:ids) ORDER BY wallet_id FOR UPDATE",Map.of("ids",ids),Long.class);
    if (locked.size()!=ids.size()) throw new IllegalStateException("이동할 지갑이 없습니다.");
    var result=new ArrayList<Long>();
    for (var c:commands) {
      if(c.fromWalletId()!=null && jdbc.update("UPDATE wallet SET balance=balance-:amount WHERE wallet_id=:id AND balance>=:amount",Map.of("amount",c.amount(),"id",c.fromWalletId()))!=1) {
        long balance=jdbc.queryForObject("SELECT balance FROM wallet WHERE wallet_id=:id",Map.of("id",c.fromWalletId()),Long.class);
        throw new BusinessException(WalletErrorCode.INSUFFICIENT_BALANCE,Map.of("balance",balance));
      }
      jdbc.update("UPDATE wallet SET balance=balance+:amount WHERE wallet_id=:id",Map.of("amount",c.amount(),"id",c.toWalletId()));
      var p=new MapSqlParameterSource().addValue("type",c.type().name()).addValue("amount",c.amount()).addValue("from",c.fromWalletId()).addValue("to",c.toWalletId()).addValue("payment",c.cause().paymentId()).addValue("refund",c.cause().refundId()).addValue("settlement",c.cause().settlementId());
      result.add(jdbc.queryForObject("INSERT INTO transfer(type,amount,from_wallet_id,to_wallet_id,payment_id,refund_id,settlement_id,occurred_at) VALUES (:type,:amount,:from,:to,:payment,:refund,:settlement,clock_timestamp()) RETURNING transfer_id",p,Long.class));
    }
    return List.copyOf(result);
  }
  private void validate(TransferCommand c) {
    if(c==null || c.type()==null || c.amount()<=0 || Objects.equals(c.fromWalletId(),c.toWalletId()) || (c.type()==TransferType.CHARGE)!=(c.fromWalletId()==null) || c.cause()==null) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    var cause=c.cause();
    boolean valid=switch(c.type()) {
      case CHARGE,PLEDGE,REG_FEE -> cause.paymentId()!=null && cause.refundId()==null && cause.settlementId()==null;
      case REFUND -> cause.paymentId()==null && cause.refundId()!=null && cause.settlementId()==null;
      case FEE,PAYOUT -> cause.paymentId()==null && cause.refundId()==null && cause.settlementId()!=null;
    };
    if(!valid) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
  }
}
