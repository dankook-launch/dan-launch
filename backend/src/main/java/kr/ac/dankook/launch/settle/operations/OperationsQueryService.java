package kr.ac.dankook.launch.settle.operations;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.web.PageResponse;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OperationsQueryService {
    public record RefundCounts(long pending, long done, long failed) {}
    public record Project(long projectId, String name, OffsetDateTime judgedAt, long goalAmount, Long confirmedAmount, String status) {}
    public record Row(long projectId, String name, OffsetDateTime judgedAt, long goalAmount, long confirmedAmount,
                      String status, RefundCounts refund, Long settlementId, String settlementStatus) {}
    public record Refund(long refundId, String memberName, long amount, String status, int attemptCount, String lastError, OffsetDateTime completedAt) {}
    public record Settlement(long settlementId, long grossAmount, long feeAmount, long netAmount, String status, String recipientName, String lastError, OffsetDateTime paidAt) {}
    public record Item(long paymentId, String memberName, long amount) {}
    public record Transfer(String type, long amount, OffsetDateTime occurredAt, String toName) {}
    public record Job(long jobId, String jobType, String status, int targetCount, int completedCount, int failedCount, OffsetDateTime startedAt, OffsetDateTime endedAt) {}
    public record Detail(Project project, List<Refund> refunds, Settlement settlement, List<Item> settlementItems, List<Transfer> settlementTransfers, List<Job> jobs) {}

    private final NamedParameterJdbcTemplate jdbc;
    public OperationsQueryService(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    public PageResponse<Row> list(int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        long total = jdbc.queryForObject("SELECT count(*) FROM project WHERE judged_at IS NOT NULL", Map.of(), Long.class);
        // Pagination depends only on project columns; choose the page before expanding pledges.
        // Keep a single statement snapshot for page membership and its refund/settlement aggregates.
        var rows = jdbc.query("""
                WITH page_projects AS MATERIALIZED (
                    SELECT project_id,name,judged_at,goal_amount,confirmed_amount,status
                      FROM project WHERE judged_at IS NOT NULL
                     ORDER BY judged_at DESC,project_id DESC LIMIT :size OFFSET :offset
                )
                SELECT p.project_id,p.name,p.judged_at,p.goal_amount,p.confirmed_amount,p.status,
                       COUNT(r.refund_id) FILTER (WHERE r.status='PENDING') AS pending,
                       COUNT(r.refund_id) FILTER (WHERE r.status='DONE') AS done,
                       COUNT(r.refund_id) FILTER (WHERE r.status='FAILED') AS failed,
                       s.settlement_id,s.status AS settlement_status
                  FROM page_projects p LEFT JOIN pledge pl ON pl.project_id=p.project_id
                  LEFT JOIN payment pay ON pay.pledge_id=pl.pledge_id
                  LEFT JOIN refund r ON r.payment_id=pay.payment_id AND r.reason='FUNDING_FAILED'
                  LEFT JOIN settlement s ON s.project_id=p.project_id
                 GROUP BY p.project_id,p.name,p.judged_at,p.goal_amount,p.confirmed_amount,p.status,
                          s.settlement_id
                 ORDER BY p.judged_at DESC,p.project_id DESC
                """, Map.of("size", size, "offset", (long) page*size), (r, n) -> new Row(
                r.getLong("project_id"), r.getString("name"), r.getObject("judged_at", OffsetDateTime.class),
                r.getLong("goal_amount"), r.getLong("confirmed_amount"), r.getString("status"),
                new RefundCounts(r.getLong("pending"), r.getLong("done"), r.getLong("failed")),
                r.getObject("settlement_id", Long.class), r.getString("settlement_status")));
        return PageResponse.of(rows, page, size, total);
    }

    public Detail detail(long projectId) {
        var params = Map.of("id", projectId);
        var project = jdbc.query("""
                SELECT project_id,name,judged_at,goal_amount,confirmed_amount,status FROM project WHERE project_id=:id
                """, params, (r, n) -> new Project(r.getLong("project_id"), r.getString("name"),
                r.getObject("judged_at", OffsetDateTime.class), r.getLong("goal_amount"),
                r.getObject("confirmed_amount", Long.class), r.getString("status"))).stream().findFirst()
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        var refunds = jdbc.query("""
                SELECT r.refund_id,m.name,r.amount,r.status,r.attempt_count,r.last_error,r.completed_at
                  FROM refund r JOIN payment pay USING(payment_id) JOIN pledge pl USING(pledge_id)
                  JOIN member m ON m.member_id=pay.member_id
                 WHERE pl.project_id=:id AND r.reason='FUNDING_FAILED' ORDER BY r.refund_id
                """, params, (r, n) -> new Refund(r.getLong("refund_id"), r.getString("name"), r.getLong("amount"),
                r.getString("status"), r.getInt("attempt_count"), r.getString("last_error"), r.getObject("completed_at", OffsetDateTime.class)));
        var settlement = jdbc.query("""
                SELECT s.*,m.name AS recipient_name FROM settlement s LEFT JOIN member m ON m.member_id=s.recipient_member_id
                 WHERE s.project_id=:id
                """, params, (r, n) -> new Settlement(r.getLong("settlement_id"), r.getLong("gross_amount"),
                r.getLong("fee_amount"), r.getLong("net_amount"), r.getString("status"), r.getString("recipient_name"),
                r.getString("last_error"), r.getObject("paid_at", OffsetDateTime.class))).stream().findFirst().orElse(null);
        var items = jdbc.query("""
                SELECT i.payment_id,m.name,i.included_amount FROM settlement_item i JOIN settlement s USING(settlement_id)
                  JOIN payment pay USING(payment_id) JOIN member m ON m.member_id=pay.member_id
                 WHERE s.project_id=:id ORDER BY i.payment_id
                """, params, (r, n) -> new Item(r.getLong("payment_id"), r.getString("name"), r.getLong("included_amount")));
        var transfers = jdbc.query("""
                SELECT t.type,t.amount,t.occurred_at,COALESCE(m.name,'플랫폼') AS to_name
                  FROM transfer t JOIN settlement s USING(settlement_id) JOIN wallet w ON w.wallet_id=t.to_wallet_id
                  LEFT JOIN member m ON m.member_id=w.member_id WHERE s.project_id=:id ORDER BY t.transfer_id
                """, params, (r, n) -> new Transfer(r.getString("type"), r.getLong("amount"),
                r.getObject("occurred_at", OffsetDateTime.class), r.getString("to_name")));
        var jobs = jdbc.query("SELECT * FROM job WHERE project_id=:id ORDER BY started_at DESC,job_id DESC", params,
                (r, n) -> new Job(r.getLong("job_id"), r.getString("job_type"), r.getString("status"), r.getInt("target_count"),
                        r.getInt("completed_count"), r.getInt("failed_count"), r.getObject("started_at", OffsetDateTime.class),
                        r.getObject("ended_at", OffsetDateTime.class)));
        return new Detail(project, refunds, settlement, items, transfers, jobs);
    }
}
