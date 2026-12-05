package kr.ac.dankook.launch.settle.reward;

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
public class RewardQueryService {
    public enum Filter { ALL, UNDELIVERED, SENT, FAILED, DIRECT_DONE }
    public record Group(long minAmount, String name, long total, long undelivered) {}
    public record Groups(boolean rewardEnabled, List<Group> groups) {}
    record GroupSnapshot(String status, Group group) {}
    record ExportRow(RewardDeliveryViews.Row row, String benefitName) {}

    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectProvider<TeamAuthorization> teams;

    public RewardQueryService(NamedParameterJdbcTemplate jdbc, ObjectProvider<TeamAuthorization> teams) {
        this.jdbc = jdbc;
        this.teams = teams;
    }

    public Groups groups(long memberId, long projectId) {
        long team = authorize(memberId,projectId);
        // Project status, counts and rewardEnabled come from one SQL snapshot.
        var snapshots = jdbc.query("""
                SELECT p.status,g.min_amount,g.name,g.total,g.undelivered
                FROM project p LEFT JOIN (
                    SELECT pb.min_amount,b.name,COUNT(*) AS total,
                           COUNT(*) FILTER (WHERE d.delivery_id IS NULL) AS undelivered
                    FROM pledge_benefit pb JOIN pledge pl ON pl.pledge_id=pb.pledge_id
                    JOIN benefit b ON b.project_id=pb.project_id AND b.min_amount=pb.min_amount
                    LEFT JOIN delivery d ON d.pledge_id=pb.pledge_id AND d.project_id=pb.project_id
                        AND d.min_amount=pb.min_amount
                    WHERE pb.project_id=:project AND pb.status='GRANTED' AND pl.status='PAID'
                    GROUP BY pb.min_amount,b.name
                ) g ON p.status IN ('ONGOING','SUCCEEDED','RELEASED')
                WHERE p.project_id=:project AND p.team_id=:team ORDER BY g.min_amount
                """,Map.of("project",projectId,"team",team), (r,n) -> new GroupSnapshot(r.getString("status"),
                r.getObject("min_amount")==null ? null : new Group(r.getLong("min_amount"),r.getString("name"),
                        r.getLong("total"),r.getLong("undelivered"))));
        if (snapshots.isEmpty()) throw new BusinessException(CommonErrorCode.NOT_FOUND);
        String status = snapshots.getFirst().status();
        return new Groups("SUCCEEDED".equals(status) || "RELEASED".equals(status),
                snapshots.stream().map(GroupSnapshot::group).filter(g -> g!=null).toList());
    }

    public List<RewardDeliveryViews.Row> list(long memberId, long projectId, long minAmount, Filter filter) {
        return rows(memberId,projectId,minAmount,filter).stream().map(ExportRow::row).toList();
    }

    public byte[] csv(long memberId, long projectId, long minAmount) {
        return RewardCsv.encode(rows(memberId,projectId,minAmount,Filter.ALL));
    }

    private List<ExportRow> rows(long memberId, long projectId, long minAmount, Filter filter) {
        if (minAmount<=0 || filter==null) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        long team = authorize(memberId,projectId);
        // Outer project row distinguishes a missing project from an empty selection.
        // State restriction is in this data SQL, not an earlier status check that can become stale.
        var rows = jdbc.query("""
                SELECT p.project_id,r.* FROM project p LEFT JOIN (
                    SELECT pl.pledge_id,m.name,m.email,pl.amount,pl.pledged_at,pb.min_amount,
                           b.name AS benefit_name,d.delivery_id,d.method,d.status AS delivery_status,
                           d.code_url,d.memo,d.delivered_at,
                           (SELECT COUNT(*) FROM email_log e WHERE e.delivery_id=d.delivery_id) AS attempts
                    FROM pledge_benefit pb JOIN pledge pl ON pl.pledge_id=pb.pledge_id
                    JOIN member m ON m.member_id=pl.member_id
                    JOIN benefit b ON b.project_id=pb.project_id AND b.min_amount=pb.min_amount
                    LEFT JOIN delivery d ON d.pledge_id=pb.pledge_id AND d.project_id=pb.project_id
                        AND d.min_amount=pb.min_amount
                    WHERE pb.project_id=:project AND pb.min_amount=:min
                        AND pb.status='GRANTED' AND pl.status='PAID'
                        AND (:filter='ALL' OR (:filter='UNDELIVERED' AND d.delivery_id IS NULL)
                             OR d.status=:filter)
                ) r ON p.status IN ('ONGOING','SUCCEEDED','RELEASED')
                WHERE p.project_id=:project AND p.team_id=:team
                ORDER BY r.pledged_at,r.pledge_id
                """,Map.of("project",projectId,"team",team,"min",minAmount,"filter",filter.name()),
                (r,n) -> r.getObject("pledge_id")==null ? null : new ExportRow(new RewardDeliveryViews.Row(
                        r.getLong("pledge_id"),r.getString("name"),r.getString("email"),r.getLong("amount"),
                        r.getObject("pledged_at",OffsetDateTime.class),r.getLong("min_amount"),
                        r.getObject("delivery_id",Long.class),r.getString("method"),r.getString("delivery_status"),
                        r.getString("code_url"),r.getString("memo"),r.getObject("delivered_at",OffsetDateTime.class),
                        r.getLong("attempts")),r.getString("benefit_name")));
        if (rows.isEmpty()) throw new BusinessException(CommonErrorCode.NOT_FOUND);
        return rows.stream().filter(r -> r!=null).toList();
    }

    private long authorize(long memberId, long projectId) {
        if (memberId<=0 || projectId<=0) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        TeamAuthorization authorization = teams.getIfAvailable();
        if (authorization==null) throw new BusinessException(CommonErrorCode.BUSY);
        return authorization.requireProjectMember(memberId,projectId);
    }
}
