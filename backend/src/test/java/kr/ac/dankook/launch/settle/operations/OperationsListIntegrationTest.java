package kr.ac.dankook.launch.settle.operations;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.*;
import kr.ac.dankook.launch.common.web.PageResponse;
import kr.ac.dankook.launch.support.IntegrationTestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.annotation.Transactional;

/** SQL-only read fixtures, rolled back per test. These are not financial flow/IC tests. */
@Transactional
class OperationsListIntegrationTest extends IntegrationTestSupport {
    @Autowired OperationsQueryService operations;
    private String beforeSql;
    private long member, team;
    private final List<Long> projects = new ArrayList<>();
    private long mixed, empty, pending, failed, paid, released, ongoing, rejected;

    @BeforeEach
    void fixtures() throws Exception {
        beforeSql = new ClassPathResource("settle/operations-list-before.sql").getContentAsString(StandardCharsets.UTF_8);
        member = jdbc.queryForObject("""
                INSERT INTO member(email,password_hash,name,privacy_consent_at)
                VALUES (:email,'test','목록 회귀',clock_timestamp()) RETURNING member_id
                """, Map.of("email", UUID.randomUUID()+"@test.local"), Long.class);
        team = jdbc.queryForObject("INSERT INTO team(name) VALUES ('목록 회귀') RETURNING team_id", Map.of(), Long.class);
        mixed = project("FAILED", "2099-01-01T12:00:00+09:00");
        empty = project("FAILED", "2099-01-01T12:00:00+09:00");
        pending = project("SUCCEEDED", "2099-01-01T12:00:00+09:00");
        failed = project("SUCCEEDED", "2099-01-02T12:00:00+09:00");
        paid = project("SUCCEEDED", "2099-01-02T12:00:00+09:00");
        released = project("RELEASED", "2099-01-03T12:00:00+09:00");
        ongoing = project("ONGOING", null);
        rejected = project("REJECTED", null);
        settlement(pending, "PENDING"); settlement(failed, "FAILED");
        settlement(paid, "PAID"); settlement(released, "PAID");
        pledge(mixed, "PAID", "FUNDING_FAILED", "PENDING", true);
        pledge(mixed, "PAID", "FUNDING_FAILED", "FAILED", true);
        pledge(mixed, "REFUNDED", "FUNDING_FAILED", "DONE", true);
        pledge(mixed, "REFUNDED", "FUNDING_FAILED", "DONE", true);
        pledge(mixed, "CANCELED", "CANCEL", "DONE", true);
        pledge(mixed, "PAID", null, null, true);
        pledge(mixed, "PAID", null, null, false); // left joins must not drop this project
        pledge(paid, "PAID", null, null, true);
        long fee = jdbc.queryForObject("""
                INSERT INTO payment(member_id,type,amount,project_id)
                VALUES (:member,'REG_FEE',10000,:project) RETURNING payment_id
                """, Map.of("member", member, "project", mixed), Long.class);
        jdbc.update("""
                INSERT INTO refund(payment_id,amount,reason,status,completed_at)
                VALUES (:id,10000,'REVIEW_REJECTED','DONE',clock_timestamp())
                """, Map.of("id", fee));
    }

    private long project(String state, String judged) {
        var p = new HashMap<String,Object>();
        p.put("team", team); p.put("state", state);
        p.put("judged", judged == null ? null : OffsetDateTime.parse(judged));
        long id = jdbc.queryForObject("""
                INSERT INTO project(team_id,name,tagline,category,image_url,video_url,problem_description,
                  progress_stage,goal_amount,start_at,end_at,release_due_date,status,benefit_policy,
                  confirmed_amount,judged_at,released_at)
                VALUES (:team,'페이지 검증','test','DIGITAL','image','video','problem','BETA',1000,
                  '2025-01-01+09','2025-02-01+09','2025-03-01',:state,'CUMULATIVE',
                  CASE WHEN CAST(:judged AS timestamptz) IS NOT NULL THEN 1000 END,:judged,
                  CASE WHEN :state='RELEASED' THEN CAST(:judged AS timestamptz)+interval '1 day' END)
                RETURNING project_id
                """, p, Long.class);
        if (judged != null) projects.add(id);
        return id;
    }

    private void settlement(long project, String state) {
        jdbc.update("""
                INSERT INTO settlement(project_id,recipient_member_id,gross_amount,fee_rate,fee_amount,net_amount,status,paid_at)
                VALUES (:project,CASE WHEN :state='PAID' THEN :member END,1000,0.06,60,940,:state,
                        CASE WHEN :state='PAID' THEN clock_timestamp() END)
                """, Map.of("project", project, "state", state, "member", member));
    }

    private void pledge(long project, String state, String reason, String refundState, boolean payment) {
        long id = jdbc.queryForObject("""
                INSERT INTO pledge(member_id,project_id,amount,status,canceled_at)
                VALUES (:member,:project,1000,:state,CASE WHEN :state='CANCELED' THEN clock_timestamp() END)
                RETURNING pledge_id
                """, Map.of("member", member, "project", project, "state", state), Long.class);
        if (!payment) return;
        long pay = jdbc.queryForObject("""
                INSERT INTO payment(member_id,type,amount,pledge_id)
                VALUES (:member,'PLEDGE',1000,:id) RETURNING payment_id
                """, Map.of("member", member, "id", id), Long.class);
        if (reason != null) jdbc.update("""
                INSERT INTO refund(payment_id,amount,reason,status,completed_at)
                VALUES (:id,1000,:reason,:state,CASE WHEN :state='DONE' THEN clock_timestamp() END)
                """, Map.of("id", pay, "reason", reason, "state", refundState));
    }

    private PageResponse<OperationsQueryService.Row> before(int page, int size) {
        var rows = jdbc.query(beforeSql, Map.of("size", size, "offset", (long)page*size), (r,n) ->
                new OperationsQueryService.Row(r.getLong("project_id"),r.getString("name"),
                        r.getObject("judged_at",OffsetDateTime.class),r.getLong("goal_amount"),
                        r.getLong("confirmed_amount"),r.getString("status"),
                        new OperationsQueryService.RefundCounts(r.getLong("pending"),r.getLong("done"),r.getLong("failed")),
                        r.getObject("settlement_id",Long.class),r.getString("settlement_status")));
        return PageResponse.of(rows,page,size,count("SELECT count(*) FROM project WHERE judged_at IS NOT NULL",Map.of()));
    }

    @Test
    void everyPageAndAllDtoFieldsMatchPreviousSql() {
        for (int size : new int[] {1,2,3,20,100}) {
            int pages = before(0,size).totalPages();
            for (int page=0;page<=pages;page++) assertThat(operations.list(page,size)).isEqualTo(before(page,size));
        }
    }

    @Test
    void timestampTiesPageBoundariesAndOutOfRangePreserveStableProjectOrder() {
        var ordered = operations.list(0,100).content().stream().map(OperationsQueryService.Row::projectId)
                .filter(projects::contains).toList();
        assertThat(ordered).containsExactly(released,paid,failed,pending,empty,mixed);
        var all = new ArrayList<Long>();
        int pages = operations.list(0,2).totalPages();
        for (int page=0;page<pages;page++) operations.list(page,2).content().forEach(r -> all.add(r.projectId()));
        assertThat(all).doesNotHaveDuplicates().containsAll(projects).doesNotContain(ongoing,rejected);
        var beyond = operations.list(Integer.MAX_VALUE,100);
        assertThat(beyond).isEqualTo(before(Integer.MAX_VALUE,100));
        assertThat(beyond.content()).isEmpty();
        assertThat(beyond.totalElements()).isEqualTo(operations.list(0,100).totalElements());
    }

    @Test
    void countsIncludeCompletedRefundsButExcludeOtherReasonsAndKeepZeroRows() {
        var rows = operations.list(0,100).content();
        var mixedRow = rows.stream().filter(r -> r.projectId()==mixed).findFirst().orElseThrow();
        assertThat(mixedRow.refund()).isEqualTo(new OperationsQueryService.RefundCounts(1,2,1));
        assertThat(mixedRow.settlementId()).isNull(); assertThat(mixedRow.settlementStatus()).isNull();
        var emptyRow = rows.stream().filter(r -> r.projectId()==empty).findFirst().orElseThrow();
        assertThat(emptyRow.refund()).isEqualTo(new OperationsQueryService.RefundCounts(0,0,0));
        assertThat(emptyRow.settlementId()).isNull();
        assertThat(rows.stream().filter(r -> r.projectId()==pending).findFirst().orElseThrow().settlementStatus()).isEqualTo("PENDING");
        assertThat(rows.stream().filter(r -> r.projectId()==failed).findFirst().orElseThrow().settlementStatus()).isEqualTo("FAILED");
        assertThat(rows.stream().filter(r -> r.projectId()==paid).findFirst().orElseThrow().settlementStatus()).isEqualTo("PAID");
    }

    @Test
    void adminApiKeepsCompleteJsonContractAndAccessValidation() throws Exception {
        var response = mvc.perform(get("/api/admin/operations").param("page","1").param("size","2")
                .with(user("admin").roles("ADMIN"))).andExpect(status().isOk()).andReturn().getResponse();
        // Compare wire JSON on both sides; valueToTree retains Java LongNode vs parsed IntNode.
        assertThat(om.readTree(response.getContentAsString(StandardCharsets.UTF_8)))
                .isEqualTo(om.readTree(om.writeValueAsString(before(1,2))));
        mvc.perform(get("/api/admin/operations")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/operations").with(user("user").roles("USER"))).andExpect(status().isForbidden());
        for (String size : List.of("0","101")) mvc.perform(get("/api/admin/operations").param("size",size)
                .with(user("admin").roles("ADMIN"))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/operations").param("page","-1")
                .with(user("admin").roles("ADMIN"))).andExpect(status().isBadRequest());
    }
}
