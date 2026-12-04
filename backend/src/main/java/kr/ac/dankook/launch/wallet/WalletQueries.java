package kr.ac.dankook.launch.wallet;

import java.time.*;
import java.util.*;
import kr.ac.dankook.launch.common.code.TransferType;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.WalletService;
import kr.ac.dankook.launch.common.web.PageResponse;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class WalletQueries {
  private static final ZoneId SEOUL=ZoneId.of("Asia/Seoul");
  private final NamedParameterJdbcTemplate jdbc;
  private final WalletService wallets;
  public WalletQueries(NamedParameterJdbcTemplate jdbc,WalletService wallets) {this.jdbc=jdbc;this.wallets=wallets;}
  public record TransferView(long transferId,String type,OffsetDateTime occurredAt,long delta,long balanceAfter,String projectName) {}
  public record RevenueItem(long transferId,String type,long amount,OffsetDateTime occurredAt,String projectName) {}
  public record RevenueView(LocalDate from,LocalDate to,long regFee,long regFeeRefund,long successFee,long net,long platformBalance,long allTimeNet,boolean consistent,PageResponse<RevenueItem> items) {}
  public record DateRange(LocalDate from,LocalDate to) {
    public static DateRange resolve(LocalDate from,LocalDate to,boolean revenue) {
      LocalDate today=LocalDate.now(SEOUL);
      LocalDate start=from==null?(revenue?today.withDayOfMonth(1):today.minusDays(89)):from;
      LocalDate end=to==null?today:to;
      if(start.isAfter(end) || end.getYear()>9998 || start.getYear()<1) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
      return new DateRange(start,end);
    }
    MapSqlParameterSource params(TransferType type,int page,int size) {
      if(page<0 || size<1 || size>100) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
      return new MapSqlParameterSource().addValue("fromTs",from.atStartOfDay(SEOUL).toOffsetDateTime()).addValue("toTs",to.plusDays(1).atStartOfDay(SEOUL).toOffsetDateTime()).addValue("type",type==null?null:type.name()).addValue("size",size).addValue("offset",(long)page*size);
    }
  }
  private static final String PROJECT_JOINS="""
    LEFT JOIN payment pay ON pay.payment_id=r.payment_id
    LEFT JOIN pledge pl_pay ON pl_pay.pledge_id=pay.pledge_id
    LEFT JOIN project pj_pay ON pj_pay.project_id=COALESCE(pl_pay.project_id,pay.project_id)
    LEFT JOIN refund rf ON rf.refund_id=r.refund_id
    LEFT JOIN payment rpay ON rpay.payment_id=rf.payment_id
    LEFT JOIN pledge pl_ref ON pl_ref.pledge_id=rpay.pledge_id
    LEFT JOIN project pj_ref ON pj_ref.project_id=COALESCE(pl_ref.project_id,rpay.project_id)
    LEFT JOIN settlement st ON st.settlement_id=r.settlement_id
    LEFT JOIN project pj_set ON pj_set.project_id=st.project_id
    """;
  private static final String PROJECT_NAME="COALESCE(pj_pay.name,pj_ref.name,pj_set.name)";
  private static final String FILTER=" WHERE (CAST(:type AS VARCHAR) IS NULL OR r.type=CAST(:type AS VARCHAR)) AND r.occurred_at>=:fromTs AND r.occurred_at<:toTs ";
  private static final String MOVES="""
    WITH my AS (SELECT wallet_id FROM wallet WHERE member_id=:member),
    moves AS (
      SELECT t.transfer_id,t.type,t.occurred_at,t.amount AS delta,t.payment_id,t.refund_id,t.settlement_id FROM transfer t JOIN my ON t.to_wallet_id=my.wallet_id
      UNION ALL
      SELECT t.transfer_id,t.type,t.occurred_at,-t.amount AS delta,t.payment_id,t.refund_id,t.settlement_id FROM transfer t JOIN my ON t.from_wallet_id=my.wallet_id
    ), running AS (SELECT m.*,SUM(m.delta) OVER (ORDER BY m.transfer_id) AS balance_after FROM moves m)
    """;
  @Transactional(readOnly=true)
  public PageResponse<TransferView> transfers(long member,TransferType type,LocalDate from,LocalDate to,int page,int size) {
    if(type==TransferType.FEE) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    var p=DateRange.resolve(from,to,false).params(type,page,size).addValue("member",member);
    long total=jdbc.queryForObject(MOVES+"SELECT COUNT(*) FROM running r"+FILTER,p,Long.class);
    var rows=jdbc.query(MOVES+"SELECT r.*,"+PROJECT_NAME+" AS project_name FROM running r "+PROJECT_JOINS+FILTER+" ORDER BY r.transfer_id DESC LIMIT :size OFFSET :offset",p,(rs,i)->new TransferView(rs.getLong("transfer_id"),rs.getString("type"),rs.getObject("occurred_at",OffsetDateTime.class),rs.getLong("delta"),rs.getLong("balance_after"),rs.getString("project_name")));
    return PageResponse.of(rows,page,size,total);
  }
  @Transactional(readOnly=true)
  public RevenueView revenue(TransferType type,LocalDate from,LocalDate to,int page,int size) {
    if(type!=null && !Set.of(TransferType.REG_FEE,TransferType.REFUND,TransferType.FEE).contains(type)) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    var range=DateRange.resolve(from,to,true);
    var p=range.params(type,page,size).addValue("platform",wallets.platformWalletId());
    String platform=" FROM transfer r WHERE (r.to_wallet_id=:platform OR r.from_wallet_id=:platform) ";
    String inRange="r.occurred_at>=:fromTs AND r.occurred_at<:toTs";
    String sums="SELECT COALESCE(SUM(r.amount) FILTER (WHERE r.type='REG_FEE' AND "+inRange+"),0) AS reg_fee, COALESCE(SUM(r.amount) FILTER (WHERE r.type='REFUND' AND "+inRange+"),0) AS reg_refund, COALESCE(SUM(r.amount) FILTER (WHERE r.type='FEE' AND "+inRange+"),0) AS fee, COALESCE(SUM(CASE WHEN r.type='REFUND' THEN -r.amount WHEN r.type IN ('REG_FEE','FEE') THEN r.amount ELSE 0 END),0) AS all_net, (SELECT balance FROM wallet WHERE wallet_id=:platform) AS balance";
    // 수입과 잔액은 하나의 SQL 스냅샷에서 읽어 READ COMMITTED에서도 허위 불일치를 피한다.
    var totals=jdbc.queryForMap(sums+platform,p);
    long reg=((Number)totals.get("reg_fee")).longValue(),refund=((Number)totals.get("reg_refund")).longValue(),fee=((Number)totals.get("fee")).longValue();
    long allNet=((Number)totals.get("all_net")).longValue();
    long balance=((Number)totals.get("balance")).longValue();
    String scope=" AND (r.to_wallet_id=:platform OR r.from_wallet_id=:platform) ";
    long total=jdbc.queryForObject("SELECT COUNT(*) FROM transfer r"+FILTER+scope,p,Long.class);
    var rows=jdbc.query("SELECT r.*,"+PROJECT_NAME+" AS project_name FROM transfer r "+PROJECT_JOINS+FILTER+scope+" ORDER BY r.transfer_id DESC LIMIT :size OFFSET :offset",p,(rs,i)->new RevenueItem(rs.getLong("transfer_id"),rs.getString("type"),rs.getLong("amount"),rs.getObject("occurred_at",OffsetDateTime.class),rs.getString("project_name")));
    return new RevenueView(range.from(),range.to(),reg,refund,fee,reg-refund+fee,balance,allNet,allNet==balance,PageResponse.of(rows,page,size,total));
  }
}
