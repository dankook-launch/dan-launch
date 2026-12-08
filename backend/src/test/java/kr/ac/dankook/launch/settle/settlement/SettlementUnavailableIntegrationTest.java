package kr.ac.dankook.launch.settle.settlement;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.util.Map;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.settle.support.FinancialIntegrationSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;

/** A 포트를 추가하지 않은 운영 구성에서 임의 수령인 지급이 없는지 확인한다. */
@org.springframework.context.annotation.Import(kr.ac.dankook.launch.support.WithoutTeamAuthorization.class)
class SettlementUnavailableIntegrationTest extends FinancialIntegrationSupport {
    @Autowired ClosingService closing;
    @Autowired SettlementService settlements;
    @Autowired ObjectProvider<TeamAuthorization> teams;
    @Test void missingAuthorizationNeverExposesTeamFinancialData() throws Exception {
        long project=project(1000,false), member=member(0);
        var principal=new kr.ac.dankook.launch.common.security.LoginMember(member,"test@test.local","test","ADMIN","x");
        mvc.perform(get("/api/manage/projects/{id}/settlement",project).with(user(principal)))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("BUSY"))
                .andExpect(jsonPath("$.settlement").doesNotExist()).andExpect(jsonPath("$.goalAmount").doesNotExist());
    }
    @Test void missingTeamAuthorizationPreservesPendingMoneyAndReturns503WithoutJob() throws Exception {
        assertThat(teams.getIfAvailable()).isNull();
        long project=project(1000,false); pledge(member(5000),project,5000,false);
        expire(project); closing.closeDueProjects();
        long id=count("SELECT settlement_id FROM settlement WHERE project_id=:id",Map.of("id",project));
        settlements.payPending();
        mvc.perform(post("/api/admin/settlements/{id}/retry",id).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("BUSY"));
        assertThat(jdbc.queryForObject("SELECT status FROM settlement WHERE settlement_id=:id",Map.of("id",id),String.class)).isEqualTo("PENDING");
        assertThat(wallets.balanceOf(wallets.projectWalletId(project))).isEqualTo(5000);
        assertThat(count("SELECT count(*) FROM transfer WHERE settlement_id=:id",Map.of("id",id))).isZero();
        assertThat(count("SELECT count(*) FROM job WHERE project_id=:id AND job_type='SETTLE'",Map.of("id",project))).isZero();
    }
}
