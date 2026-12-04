package kr.ac.dankook.launch.settle.settlement;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Map;
import java.util.Optional;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.settle.refund.RefundBatchService;
import kr.ac.dankook.launch.settle.support.FinancialIntegrationSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

@Import(TeamSettlementIntegrationTest.TeamPortConfig.class)
class TeamSettlementIntegrationTest extends FinancialIntegrationSupport {
    @Autowired TeamSettlementQueryService queries;
    @Autowired ClosingService closing;
    @Autowired SettlementService settlements;
    @Autowired RefundBatchService batch;

    /** A 미구현으로 조회 권한/대표 계약만 테스트에서 제공. 운영 코드에는 포함되지 않는다. */
    @TestConfiguration
    static class TeamPortConfig {
        @Bean TeamAuthorization teamSettlementTestAuthorization(NamedParameterJdbcTemplate jdbc) {
            return new TeamAuthorization() {
                public long requireProjectMember(long member, long project) {
                    var ids = jdbc.queryForList("SELECT team_id FROM project WHERE project_id=:id", Map.of("id", project), Long.class);
                    if (ids.isEmpty()) throw new BusinessException(CommonErrorCode.NOT_FOUND);
                    if (roleInProject(member, project).isEmpty()) throw new BusinessException(CommonErrorCode.FORBIDDEN);
                    return ids.getFirst();
                }
                public Optional<String> roleInProject(long member, long project) {
                    return jdbc.queryForList("""
                            SELECT tm.role FROM team_member tm JOIN project p ON p.team_id=tm.team_id
                            WHERE p.project_id=:project AND tm.member_id=:member AND tm.status='ACTIVE'
                            """, Map.of("project", project, "member", member), String.class).stream().findFirst();
                }
                public long currentLeaderOf(long team) {
                    return jdbc.queryForObject("SELECT member_id FROM team_member WHERE team_id=:id AND status='ACTIVE' AND role='LEADER'", Map.of("id", team), Long.class);
                }
                public void requireActiveMember(long m, long t) { throw new UnsupportedOperationException(); }
                public void requireLeader(long m, long t) { throw new UnsupportedOperationException(); }
                public long requireProjectLeader(long m, long p) { throw new UnsupportedOperationException(); }
                public boolean isActiveMember(long m, long t) { throw new UnsupportedOperationException(); }
            };
        }
    }

    void join(long project, long member, String role) {
        jdbc.update("""
                INSERT INTO team_member(team_id,member_id,role,status)
                SELECT team_id,:member,:role,'ACTIVE' FROM project WHERE project_id=:project
                """, Map.of("project", project, "member", member, "role", role));
    }
    LoginMember login(long member, String role) { return new LoginMember(member,"team@test.local","테스트 팀원",role,"x"); }
    long close(long project) {
        expire(project); closing.closeDueProjects();
        return count("SELECT settlement_id FROM settlement WHERE project_id=:id",Map.of("id",project));
    }

    @Test void ongoingHasNullConfirmedAmountAndNoSettlementOrRefunds() throws Exception {
        long project=project(10000,false), member=member(0); join(project,member,"MEMBER");
        mvc.perform(get("/api/manage/projects/{id}/settlement",project).with(user(login(member,"USER"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.projectId").value(project))
                .andExpect(jsonPath("$.status").value("ONGOING")).andExpect(jsonPath("$.isLeader").value(false))
                .andExpect(jsonPath("$.confirmedAmount").isEmpty()).andExpect(jsonPath("$.settlement").isEmpty())
                .andExpect(jsonPath("$.refundProgress").isEmpty()).andExpect(jsonPath("$.jobs").isEmpty());
    }

    @Test void successfulPayoutShowsOnlyOwnProjectAmountsRecipientAndJobs() throws Exception {
        long project=project(150000,false), leader=member(0), teammate=member(0);
        join(project,leader,"LEADER"); join(project,teammate,"MEMBER");
        for(int i=0;i<3;i++) pledge(member(60000),project,60000,false);
        long sid=close(project);
        assertThat(queries.get(leader,project).settlement().status()).isEqualTo("PENDING");
        assertThat(settlements.retry(sid).status()).isEqualTo("PAID");
        long otherProject=project(1000,false); pledge(member(2000),otherProject,2000,false); close(otherProject);
        mvc.perform(get("/api/manage/projects/{id}/settlement",project).with(user(login(leader,"USER"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.isLeader").value(true))
                .andExpect(jsonPath("$.confirmedAmount").value(180000))
                .andExpect(jsonPath("$.settlement.settlementId").value(sid))
                .andExpect(jsonPath("$.settlement.feeRate").value(0.06))
                .andExpect(jsonPath("$.settlement.feeAmount").value(10800))
                .andExpect(jsonPath("$.settlement.netAmount").value(169200))
                .andExpect(jsonPath("$.settlement.status").value("PAID"))
                .andExpect(jsonPath("$.settlement.recipientName").value("D integration"))
                .andExpect(jsonPath("$.settlement.paidAt").isNotEmpty())
                .andExpect(jsonPath("$.refundProgress").isEmpty()).andExpect(jsonPath("$.jobs.length()").value(2));
        assertThat(queries.get(teammate,project).isLeader()).isFalse();
        assertThat(balance(leader)).isEqualTo(169200); // 조회로 금전 상태가 바뀌지 않는다.
    }

    @Test void failedRefundProgressIncludesCompletedPledgesAndExcludesCancellationAndRegistration() {
        long project=project(100000,false), leader=member(30000); join(project,leader,"LEADER");
        regFee(leader,project);
        var cancelled=pledge(leader,project,2000,false);
        cancelFacade.cancel(new kr.ac.dankook.launch.pledge.CancelTxService.CancelCommand(leader,cancelled.pledgeId(),key()));
        var first=pledge(member(5000),project,5000,false);
        pledge(member(5000),project,5000,false); pledge(member(5000),project,5000,false);
        expire(project); closing.closeDueProjects();
        long refund=count("SELECT refund_id FROM refund WHERE payment_id=:id",Map.of("id",paymentOf(first.pledgeId())));
        batch.retry(refund);
        // 한 건의 운영 실패 상태를 준비. 금전 변경은 실제 서비스로만 처리한다.
        jdbc.update("""
                UPDATE refund SET status='FAILED',last_error='test failure' WHERE refund_id=(
                    SELECT r.refund_id FROM refund r JOIN payment pay USING(payment_id) JOIN pledge pl USING(pledge_id)
                    WHERE pl.project_id=:id AND r.reason='FUNDING_FAILED' AND r.status='PENDING' ORDER BY r.refund_id LIMIT 1)
                """,Map.of("id",project));
        var view=queries.get(leader,project);
        assertThat(view.refundProgress()).isEqualTo(new TeamSettlementQueryService.RefundProgress(3,1,1,1));
        assertThat(view.settlement()).isNull();
        batch.run(project,true);
        assertThat(queries.get(leader,project).refundProgress()).isEqualTo(new TeamSettlementQueryService.RefundProgress(3,3,0,0));
    }

    @Test void failedWithNoPledgesReportsZeroAndReleasedCanRemainPending() {
        long empty=project(1000,false), member=member(0); join(empty,member,"LEADER");
        expire(empty); closing.closeDueProjects();
        assertThat(queries.get(member,empty).confirmedAmount()).isZero();
        assertThat(queries.get(member,empty).refundProgress()).isEqualTo(new TeamSettlementQueryService.RefundProgress(0,0,0,0));
        long project=project(1000,false); join(project,member,"LEADER"); pledge(member(2000),project,2000,false); close(project);
        jdbc.update("UPDATE project SET status='RELEASED',released_at=clock_timestamp(),release_url=NULL WHERE project_id=:id",Map.of("id",project));
        var view=queries.get(member,project);
        assertThat(view.status()).isEqualTo("RELEASED"); assertThat(view.releasedAt()).isNotNull();
        assertThat(view.releaseUrl()).isNull(); assertThat(view.settlement().status()).isEqualTo("PENDING");
    }

    @Test void accessRequiresActiveProjectMembershipEvenForAdminAndMissingProjectIs404() throws Exception {
        long project=project(1000,false), member=member(0), outsider=member(0); join(project,member,"MEMBER");
        String url="/api/manage/projects/"+project+"/settlement";
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).with(user(login(outsider,"USER")))).andExpect(status().isForbidden());
        mvc.perform(get(url).with(user(login(outsider,"ADMIN")))).andExpect(status().isForbidden());
        jdbc.update("UPDATE team_member SET status='LEFT',left_at=clock_timestamp() WHERE member_id=:id",Map.of("id",member));
        mvc.perform(get(url).with(user(login(member,"USER")))).andExpect(status().isForbidden());
        mvc.perform(get("/api/manage/projects/9223372036854775807/settlement").with(user(login(member,"USER"))))
                .andExpect(status().isNotFound());
    }
}
