package kr.ac.dankook.launch.settle.integrity;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.settle.support.FinancialIntegrationSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;

class IntegrityIntegrationTest extends FinancialIntegrationSupport {
    @Autowired IntegrityService integrity;
    @Autowired ClosingService closing;

    @Test void adminCanInspectFourHealthyChecksAndOthersCannot() throws Exception {
        mvc.perform(get("/api/admin/integrity")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/integrity").with(user("user").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/integrity").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].code").value("IC-1")).andExpect(jsonPath("$[3].code").value("IC-4"));
        assertThat(integrity.check()).allSatisfy(c -> { assertThat(c.ok()).isTrue(); assertThat(c.violations()).isEmpty(); });
    }
    @Test void eachCheckReturnsActualViolationRowsAndRollbackRestoresIntegrity() {
        long project=project(1000,true); pledge(member(5000),project,5000,true);
        expire(project); closing.closeDueProjects();
        tx.executeWithoutResult(s -> {
            // 의도적 손상은 테스트 트랜잭션에서만 만들고 반드시 롤백한다.
            s.setRollbackOnly();
            jdbc.update("UPDATE wallet SET balance=balance+1 WHERE project_id=:id",Map.of("id",project));
            jdbc.update("UPDATE benefit SET remaining=remaining-1 WHERE project_id=:id",Map.of("id",project));
            jdbc.update("UPDATE settlement_item SET included_amount=included_amount-1 WHERE settlement_id=(SELECT settlement_id FROM settlement WHERE project_id=:id)",Map.of("id",project));
            assertThat(integrity.check()).allSatisfy(c -> {
                assertThat(c.ok()).isFalse(); assertThat(c.violations()).hasSize(1);
            });
            assertThat(((Number)integrity.check().get(2).violations().getFirst().get("project_id")).longValue()).isEqualTo(project);
        });
        assertThat(integrity.check()).allMatch(IntegrityService.Check::ok);
    }
    @Test void productionQueriesMatchCommonTestContract() throws Exception {
        assertThat(new ClassPathResource("settle/integrity.sql").getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(new ClassPathResource("integrity.sql").getContentAsString(StandardCharsets.UTF_8));
    }
}
