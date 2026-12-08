package kr.ac.dankook.launch.settle.closing;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ClosingRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public ClosingRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Long> findDueProjects() {
        return jdbc.queryForList("""
                SELECT project_id FROM project
                 WHERE status = 'ONGOING' AND end_at <= clock_timestamp()
                 ORDER BY end_at, project_id LIMIT 50
                """, Map.of(), Long.class);
    }

    Optional<ClosingProject> lockDueProject(long projectId) {
        return jdbc.query("""
                SELECT project_id, goal_amount, fee_rate FROM project
                 WHERE project_id = :id AND status = 'ONGOING'
                   AND end_at <= clock_timestamp()
                 FOR UPDATE
                """, Map.of("id", projectId), (rs, rowNum) -> new ClosingProject(
                rs.getLong("project_id"), rs.getLong("goal_amount"),
                rs.getBigDecimal("fee_rate"))).stream().findFirst();
    }

    long paidAmount(long projectId) {
        BigDecimal amount = jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount), 0) FROM pledge
                 WHERE project_id = :id AND status = 'PAID'
                """, Map.of("id", projectId), BigDecimal.class);
        return amount.longValueExact();
    }

    void judge(long projectId, long amount, boolean succeeded) {
        int changed = jdbc.update("""
                UPDATE project SET status = :status, confirmed_amount = :amount,
                                   judged_at = clock_timestamp()
                 WHERE project_id = :id AND status = 'ONGOING'
                """, Map.of("id", projectId, "amount", amount,
                "status", succeeded ? "SUCCEEDED" : "FAILED"));
        if (changed != 1) {
            throw new IllegalStateException("잠근 프로젝트의 판정 상태가 변경되었습니다.");
        }
    }

    void createSettlement(ClosingProject project, long amount, long fee) {
        long settlementId = jdbc.queryForObject("""
                INSERT INTO settlement
                    (project_id, gross_amount, fee_rate, fee_amount, net_amount, status)
                VALUES (:id, :amount, :rate, :fee, :net, 'PENDING')
                RETURNING settlement_id
                """, Map.of("id", project.projectId(), "amount", amount,
                "rate", project.feeRate(), "fee", fee, "net", amount - fee), Long.class);
        jdbc.update("""
                INSERT INTO settlement_item (settlement_id, payment_id, included_amount)
                SELECT :sid, pay.payment_id, pay.amount
                  FROM pledge pl JOIN payment pay ON pay.pledge_id = pl.pledge_id
                 WHERE pl.project_id = :id AND pl.status = 'PAID'
                """, Map.of("sid", settlementId, "id", project.projectId()));
        // 결제 누락·금액 불일치가 있으면 확정 상태와 불완전한 정산을 함께 롤백한다.
        BigDecimal included = jdbc.queryForObject("""
                SELECT COALESCE(SUM(included_amount), 0) FROM settlement_item
                 WHERE settlement_id = :sid
                """, Map.of("sid", settlementId), BigDecimal.class);
        if (included.longValueExact() != amount) {
            throw new IllegalStateException("정산에 포함된 결제 금액이 확정 후원액과 다릅니다.");
        }
    }

    void registerRefunds(long projectId) {
        jdbc.update("""
                INSERT INTO refund (payment_id, amount, reason, status)
                SELECT pay.payment_id, pay.amount, 'FUNDING_FAILED', 'PENDING'
                  FROM pledge pl JOIN payment pay ON pay.pledge_id = pl.pledge_id
                 WHERE pl.project_id = :id AND pl.status = 'PAID'
                ON CONFLICT (payment_id) DO NOTHING
                """, Map.of("id", projectId));
    }

    void recordSuccess(long projectId) {
        jdbc.update("""
                INSERT INTO job
                    (project_id, job_type, status, target_count, completed_count, ended_at)
                VALUES (:id, 'CLOSE', 'DONE', 1, 1, clock_timestamp())
                """, Map.of("id", projectId));
    }

    void recordFailure(long projectId) {
        // V1 job에는 사유 컬럼이 없으므로 상세 원인은 서비스 로그에 기록한다.
        jdbc.update("""
                INSERT INTO job
                    (project_id, job_type, status, target_count, failed_count, ended_at)
                VALUES (:id, 'CLOSE', 'PARTIAL_FAIL', 1, 1, clock_timestamp())
                """, Map.of("id", projectId));
    }

    record ClosingProject(long projectId, long goalAmount, BigDecimal feeRate) {}
}
