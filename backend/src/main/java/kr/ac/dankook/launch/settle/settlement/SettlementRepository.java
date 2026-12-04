package kr.ac.dankook.launch.settle.settlement;

import java.math.BigDecimal;
import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SettlementRepository {
    public record Target(long id, long projectId, long teamId, String status) {}
    public record Locked(long id, String status, long gross, long fee, long net, BigDecimal rate,
                         long confirmed, String projectStatus) {}
    public record Result(String status, String lastError) {}
    private final NamedParameterJdbcTemplate jdbc;
    public SettlementRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Long> pending() {
        return jdbc.queryForList("SELECT settlement_id FROM settlement WHERE status='PENDING' ORDER BY settlement_id LIMIT 50", Map.of(), Long.class);
    }
    public Target target(long id) {
        return jdbc.query("""
                SELECT s.settlement_id,s.project_id,p.team_id,s.status FROM settlement s
                JOIN project p ON p.project_id=s.project_id WHERE s.settlement_id=:id
                """, Map.of("id", id), (r,n) -> new Target(r.getLong(1),r.getLong(2),r.getLong(3),r.getString(4)))
                .stream().findFirst().orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }
    public Locked lock(Target target) {
        // A의 대표 위임과 같은 team 잠금. 반드시 project/settlement보다 먼저 잡는다.
        jdbc.queryForObject("SELECT team_id FROM team WHERE team_id=:id FOR UPDATE", Map.of("id", target.teamId()), Long.class);
        jdbc.queryForObject("SELECT project_id FROM project WHERE project_id=:id FOR SHARE", Map.of("id", target.projectId()), Long.class);
        return jdbc.queryForObject("""
                SELECT s.*,p.confirmed_amount,p.status AS project_status FROM settlement s
                JOIN project p ON p.project_id=s.project_id WHERE s.settlement_id=:id FOR UPDATE OF s
                """, Map.of("id", target.id()), (r,n) -> new Locked(r.getLong("settlement_id"),r.getString("status"),
                r.getLong("gross_amount"),r.getLong("fee_amount"),r.getLong("net_amount"),r.getBigDecimal("fee_rate"),
                r.getLong("confirmed_amount"),r.getString("project_status")));
    }
    public boolean validItems(Target target, long gross) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT COALESCE(SUM(i.included_amount),0)=:gross AND
                       COALESCE(BOOL_AND(p.type='PLEDGE' AND p.project_id IS NULL AND
                           p.amount=i.included_amount AND pl.pledge_id IS NOT NULL AND pl.project_id=:project AND pl.status='PAID'
                           AND pl.amount=i.included_amount AND pl.member_id=p.member_id),false)
                FROM settlement_item i JOIN payment p ON p.payment_id=i.payment_id
                LEFT JOIN pledge pl ON pl.pledge_id=p.pledge_id WHERE i.settlement_id=:id
                """, Map.of("id",target.id(),"project",target.projectId(),"gross",gross), Boolean.class));
    }
    public void paid(long id, long recipient) {
        jdbc.update("""
                UPDATE settlement SET status='PAID',recipient_member_id=:recipient,
                    paid_at=clock_timestamp(),last_error=NULL WHERE settlement_id=:id
                """, Map.of("id",id,"recipient",recipient));
    }
    public void fail(long id, String message) {
        jdbc.update("UPDATE settlement SET status='FAILED',last_error=LEFT(:message,500) WHERE settlement_id=:id AND status<>'PAID'",
                Map.of("id",id,"message",message));
    }
    public Result result(long id) {
        return jdbc.queryForObject("SELECT status,last_error FROM settlement WHERE settlement_id=:id", Map.of("id",id),
                (r,n) -> new Result(r.getString(1),r.getString(2)));
    }
    public long startJob(long project) {
        return jdbc.queryForObject("""
                INSERT INTO job(project_id,job_type,status,target_count)
                VALUES (:project,'SETTLE','RUNNING',1) RETURNING job_id
                """, Map.of("project",project), Long.class);
    }
    public void finishJob(long id, boolean success) {
        jdbc.update("""
                UPDATE job SET status=:status,completed_count=:completed,failed_count=:failed,
                    ended_at=clock_timestamp() WHERE job_id=:id
                """, Map.of("id",id,"status",success?"DONE":"PARTIAL_FAIL","completed",success?1:0,"failed",success?0:1));
    }
}
