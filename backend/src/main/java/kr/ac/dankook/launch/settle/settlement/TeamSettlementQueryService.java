package kr.ac.dankook.launch.settle.settlement;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TeamSettlementQueryService {
    public record Settlement(long settlementId, long grossAmount, BigDecimal feeRate, long feeAmount,
                             long netAmount, String status, OffsetDateTime paidAt,
                             String recipientName, String lastError) {}
    public record RefundProgress(long total, long done, long pending, long failed) {}
    public record Job(String jobType, String status, OffsetDateTime startedAt, OffsetDateTime endedAt) {}
    public record SettlementView(long projectId, String status, long goalAmount, Long confirmedAmount,
                                 OffsetDateTime judgedAt, boolean isLeader, OffsetDateTime releasedAt,
                                 String releaseUrl, Settlement settlement, RefundProgress refundProgress,
                                 List<Job> jobs) {}
    private record Project(long id, String status, long goal, Long confirmed, OffsetDateTime judgedAt,
                           OffsetDateTime releasedAt, String releaseUrl) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectProvider<TeamAuthorization> teams;

    public TeamSettlementQueryService(NamedParameterJdbcTemplate jdbc, ObjectProvider<TeamAuthorization> teams) {
        this.jdbc = jdbc;
        this.teams = teams;
    }

    public SettlementView get(long memberId, long projectId) {
        TeamAuthorization authorization = teams.getIfAvailable();
        if (authorization == null) throw new BusinessException(CommonErrorCode.BUSY);
        // 관리자 계정도 팀원 자격이 필요하다. 조회 전에 A의 프로젝트 접근 권한을 확인한다.
        authorization.requireProjectMember(memberId, projectId);
        String role = authorization.roleInProject(memberId, projectId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.FORBIDDEN));
        var params = Map.of("id", projectId);
        Project project = jdbc.query("""
                SELECT project_id,status,goal_amount,confirmed_amount,judged_at,released_at,release_url
                  FROM project WHERE project_id=:id
                """, params, (r, n) -> new Project(r.getLong("project_id"), r.getString("status"),
                r.getLong("goal_amount"), r.getObject("confirmed_amount", Long.class),
                r.getObject("judged_at", OffsetDateTime.class), r.getObject("released_at", OffsetDateTime.class),
                r.getString("release_url"))).stream().findFirst()
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        Settlement settlement = jdbc.query("""
                SELECT s.*,m.name AS recipient_name
                  FROM settlement s LEFT JOIN member m ON m.member_id=s.recipient_member_id
                 WHERE s.project_id=:id
                """, params, (r, n) -> new Settlement(r.getLong("settlement_id"), r.getLong("gross_amount"),
                r.getBigDecimal("fee_rate"), r.getLong("fee_amount"), r.getLong("net_amount"), r.getString("status"),
                r.getObject("paid_at", OffsetDateTime.class), r.getString("recipient_name"), r.getString("last_error")))
                .stream().findFirst().orElse(null);
        RefundProgress progress = null;
        if ("FAILED".equals(project.status())) {
            // 후원 상태를 PAID로 제한하면 이미 REFUNDED된 완료 건이 집계에서 사라지므로 제한하지 않는다.
            progress = jdbc.queryForObject("""
                    SELECT COUNT(*) AS total,
                           COUNT(*) FILTER (WHERE r.status='DONE') AS done,
                           COUNT(*) FILTER (WHERE r.status='PENDING') AS pending,
                           COUNT(*) FILTER (WHERE r.status='FAILED') AS failed
                      FROM refund r JOIN payment pay ON pay.payment_id=r.payment_id
                      JOIN pledge pl ON pl.pledge_id=pay.pledge_id
                     WHERE pl.project_id=:id AND r.reason='FUNDING_FAILED'
                    """, params, (r, n) -> new RefundProgress(r.getLong("total"), r.getLong("done"),
                    r.getLong("pending"), r.getLong("failed")));
        }
        List<Job> jobs = jdbc.query("""
                SELECT job_type,status,started_at,ended_at FROM job
                 WHERE project_id=:id ORDER BY started_at DESC,job_id DESC
                """, params, (r, n) -> new Job(r.getString("job_type"), r.getString("status"),
                r.getObject("started_at", OffsetDateTime.class), r.getObject("ended_at", OffsetDateTime.class)));
        return new SettlementView(project.id(), project.status(), project.goal(), project.confirmed(), project.judgedAt(),
                "LEADER".equals(role), project.releasedAt(), project.releaseUrl(), settlement, progress, jobs);
    }
}
