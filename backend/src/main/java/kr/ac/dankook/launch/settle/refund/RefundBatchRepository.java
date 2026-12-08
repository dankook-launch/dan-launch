package kr.ac.dankook.launch.settle.refund;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** 목표 미달 환불만 담당한다. 신규 즉시 환불은 RefundRepository가 담당한다. */
@Repository
public class RefundBatchRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public RefundBatchRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    List<Long> pendingProjects() {
        return jdbc.queryForList("""
                SELECT DISTINCT pl.project_id
                  FROM refund r JOIN payment pay USING(payment_id)
                  JOIN pledge pl USING(pledge_id) JOIN project p ON p.project_id=pl.project_id
                 WHERE r.reason='FUNDING_FAILED' AND r.status='PENDING' AND p.status='FAILED'
                 ORDER BY pl.project_id LIMIT 50
                """, Map.of(), Long.class);
    }

    void requireProject(long projectId) {
        if (jdbc.queryForObject("SELECT count(*) FROM project WHERE project_id=:id", Map.of("id", projectId), Long.class) == 0)
            throw new BusinessException(CommonErrorCode.NOT_FOUND);
    }

    List<Long> targets(long projectId, boolean includeFailed) {
        return jdbc.queryForList("""
                SELECT r.refund_id FROM refund r JOIN payment pay USING(payment_id)
                  JOIN pledge pl USING(pledge_id) JOIN project p ON p.project_id=pl.project_id
                 WHERE pl.project_id=:id AND p.status='FAILED' AND r.reason='FUNDING_FAILED'
                   AND (r.status='PENDING' OR (:includeFailed AND r.status='FAILED'))
                 ORDER BY r.refund_id
                """, Map.of("id", projectId, "includeFailed", includeFailed), Long.class);
    }

    Optional<Target> target(long refundId) {
        return jdbc.query("""
                SELECT r.refund_id,r.reason,r.status,r.amount,pay.payment_id,pay.type,
                       pay.member_id,pay.amount AS paid_amount,pl.pledge_id,pl.project_id,
                       pl.amount AS pledged_amount,pl.member_id AS pledge_member,p.status AS project_status
                  FROM refund r JOIN payment pay USING(payment_id)
                  LEFT JOIN pledge pl USING(pledge_id) LEFT JOIN project p ON p.project_id=pl.project_id
                 WHERE r.refund_id=:id
                """, Map.of("id", refundId), (rs, row) -> new Target(
                rs.getLong("refund_id"), rs.getLong("payment_id"), rs.getLong("pledge_id"),
                rs.getLong("project_id"), rs.getLong("member_id"), rs.getLong("amount"),
                rs.getLong("paid_amount"), rs.getLong("pledged_amount"), rs.getLong("pledge_member"),
                rs.getString("type"), rs.getString("reason"), rs.getString("status"),
                rs.getString("project_status"))).stream().findFirst();
    }

    String lockPledge(long pledgeId) {
        return jdbc.queryForObject("SELECT status FROM pledge WHERE pledge_id=:id FOR UPDATE", Map.of("id", pledgeId), String.class);
    }

    String lockRefund(long refundId) {
        return jdbc.queryForObject("SELECT status FROM refund WHERE refund_id=:id FOR UPDATE", Map.of("id", refundId), String.class);
    }

    void complete(Target target) {
        int refund = jdbc.update("""
                UPDATE refund SET status='DONE',attempt_count=attempt_count+1,last_error=NULL,
                                  completed_at=clock_timestamp()
                 WHERE refund_id=:id AND status IN ('PENDING','FAILED')
                """, Map.of("id", target.refundId()));
        int pledge = jdbc.update("UPDATE pledge SET status='REFUNDED' WHERE pledge_id=:id AND status='PAID'",
                Map.of("id", target.pledgeId()));
        if (refund != 1 || pledge != 1) throw new IllegalStateException("잠근 후원·환불의 완료 상태를 변경할 수 없습니다.");
    }

    void fail(long refundId, String message) {
        jdbc.update("""
                UPDATE refund SET status='FAILED',attempt_count=attempt_count+1,last_error=LEFT(:message,500)
                 WHERE refund_id=:id AND reason='FUNDING_FAILED' AND status<>'DONE'
                """, Map.of("id", refundId, "message", message));
    }

    long startJob(long projectId, int targetCount) {
        return jdbc.queryForObject("""
                INSERT INTO job(project_id,job_type,target_count) VALUES (:id,'REFUND',:targets) RETURNING job_id
                """, Map.of("id", projectId, "targets", targetCount), Long.class);
    }

    void finishJob(long jobId, int completed, int failed) {
        int updated = jdbc.update("""
                UPDATE job SET completed_count=:completed,failed_count=:failed,status=:status,ended_at=clock_timestamp()
                 WHERE job_id=:id AND status='RUNNING'
                """, Map.of("id", jobId, "completed", completed, "failed", failed,
                "status", failed == 0 ? "DONE" : "PARTIAL_FAIL"));
        if (updated != 1) throw new IllegalStateException("환불 job 완료 기록에 실패했습니다.");
    }

    record Target(long refundId, long paymentId, long pledgeId, long projectId, long memberId,
                  long amount, long paidAmount, long pledgedAmount, long pledgeMember,
                  String paymentType, String reason, String status, String projectStatus) {
        boolean fundingFailed() {
            return "FUNDING_FAILED".equals(reason) && "PLEDGE".equals(paymentType) && "FAILED".equals(projectStatus);
        }
    }
}
