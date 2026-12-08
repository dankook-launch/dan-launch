package kr.ac.dankook.launch.settle.reward;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RewardDeliveryRepository {
    record Project(String name, String status) {}
    record Recipient(long pledgeId, long minAmount, String email, String benefitName) {}
    record Delivery(long id, long pledgeId, long minAmount, String method, String codeUrl, String memo) {}
    private final NamedParameterJdbcTemplate jdbc;
    public RewardDeliveryRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    void lockTeam(long teamId) {
        if (jdbc.queryForList("SELECT team_id FROM team WHERE team_id=:id FOR SHARE", Map.of("id",teamId),Long.class).isEmpty())
            throw new BusinessException(CommonErrorCode.NOT_FOUND);
    }
    Project lockProject(long projectId, long teamId) {
        return jdbc.query("SELECT name,status FROM project WHERE project_id=:id AND team_id=:team FOR SHARE",
                Map.of("id",projectId,"team",teamId), (r,n) -> new Project(r.getString(1),r.getString(2)))
                .stream().findFirst().orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }
    Recipient lockRecipient(long projectId, long pledgeId, long minAmount) {
        lockPledge(projectId,pledgeId);
        return lockBenefit(projectId,pledgeId,minAmount);
    }
    void lockPledge(long projectId, long pledgeId) {
        var params = Map.of("project",projectId,"pledge",pledgeId);
        String status = jdbc.queryForList("SELECT status FROM pledge WHERE pledge_id=:pledge AND project_id=:project FOR UPDATE",
                params,String.class).stream().findFirst().orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        if (!"PAID".equals(status)) throw new BusinessException(SettleErrorCode.REWARD_NOT_ALLOWED);
    }
    Recipient lockBenefit(long projectId, long pledgeId, long minAmount) {
        var params = Map.of("project",projectId,"pledge",pledgeId,"min",minAmount);
        return jdbc.query("""
                SELECT pb.status,m.email,b.name FROM pledge_benefit pb
                JOIN pledge pl ON pl.pledge_id=pb.pledge_id
                JOIN member m ON m.member_id=pl.member_id
                JOIN benefit b ON b.project_id=pb.project_id AND b.min_amount=pb.min_amount
                WHERE pb.project_id=:project AND pb.pledge_id=:pledge AND pb.min_amount=:min
                FOR UPDATE OF pb
                """, params, (r,n) -> {
                    if (!"GRANTED".equals(r.getString(1))) throw new BusinessException(SettleErrorCode.REWARD_NOT_ALLOWED);
                    return new Recipient(pledgeId,minAmount,r.getString(2),r.getString(3));
                }).stream().findFirst().orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }
    Delivery delivery(long projectId, long id, boolean lock) {
        return jdbc.query("SELECT delivery_id,pledge_id,min_amount,method,code_url,memo FROM delivery "
                        + "WHERE project_id=:project AND delivery_id=:id" + (lock ? " FOR UPDATE" : ""),
                Map.of("project",projectId,"id",id), (r,n) -> new Delivery(r.getLong(1),r.getLong(2),r.getLong(3),
                        r.getString(4),r.getString(5),r.getString(6))).stream().findFirst()
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }
    Optional<Long> insert(long projectId, long memberId, RewardDeliveryViews.Create input, String status) {
        var p = new MapSqlParameterSource().addValue("project",projectId).addValue("member",memberId)
                .addValue("pledge",input.pledgeId()).addValue("min",input.minAmount()).addValue("method",input.method().name())
                .addValue("code",input.codeUrl()).addValue("memo",input.memo()).addValue("status",status);
        return jdbc.queryForList("""
                INSERT INTO delivery(pledge_id,project_id,min_amount,method,code_url,memo,status,delivered_by,delivered_at)
                VALUES (:pledge,:project,:min,:method,:code,:memo,:status,:member,clock_timestamp())
                ON CONFLICT(pledge_id,project_id,min_amount) DO NOTHING RETURNING delivery_id
                """, p,Long.class).stream().findFirst();
    }
    int nextAttempt(long deliveryId) {
        // Caller holds delivery FOR UPDATE through log insert and delivery status update.
        return jdbc.queryForObject("SELECT COALESCE(MAX(attempt_no),0)+1 FROM email_log WHERE delivery_id=:id",
                Map.of("id",deliveryId),Integer.class);
    }
    void log(long id, int attempt, String email, String subject, String body, MockMailSender.Result result) {
        jdbc.update("""
                INSERT INTO email_log(delivery_id,attempt_no,recipient_email,subject,body,result,sent_at)
                VALUES (:id,:attempt,:email,:subject,:body,:result,clock_timestamp())
                """,Map.of("id",id,"attempt",attempt,"email",email,"subject",subject,"body",body,"result",result.name()));
    }
    void sent(long id, long memberId, String status) {
        jdbc.update("UPDATE delivery SET status=:status,delivered_by=:member,delivered_at=clock_timestamp() WHERE delivery_id=:id",
                Map.of("id",id,"member",memberId,"status",status));
    }
    void edit(long id, RewardDeliveryViews.Edit input) {
        jdbc.update("UPDATE delivery SET code_url=:code,memo=:memo WHERE delivery_id=:id",
                new MapSqlParameterSource().addValue("id",id).addValue("code",input.codeUrl()).addValue("memo",input.memo()));
    }
    RewardDeliveryViews.Row row(long projectId, long deliveryId) {
        return jdbc.queryForObject("""
                SELECT pl.pledge_id,m.name,m.email,pl.amount,pl.pledged_at,d.min_amount,d.delivery_id,
                  d.method,d.status,d.code_url,d.memo,d.delivered_at,
                  (SELECT COUNT(*) FROM email_log e WHERE e.delivery_id=d.delivery_id) AS attempts
                FROM delivery d JOIN pledge pl ON pl.pledge_id=d.pledge_id
                JOIN member m ON m.member_id=pl.member_id WHERE d.project_id=:project AND d.delivery_id=:id
                """,Map.of("project",projectId,"id",deliveryId), (r,n) -> new RewardDeliveryViews.Row(
                        r.getLong(1),r.getString(2),r.getString(3),r.getLong(4),r.getObject(5,OffsetDateTime.class),
                        r.getLong(6),r.getLong(7),r.getString(8),r.getString(9),r.getString(10),r.getString(11),
                        r.getObject(12,OffsetDateTime.class),r.getLong(13)));
    }
}
