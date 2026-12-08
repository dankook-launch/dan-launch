package kr.ac.dankook.launch.settle.reward;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Map;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

@org.springframework.context.annotation.Import(
    kr.ac.dankook.launch.support.WithoutTeamAuthorization.class)
class RewardDeliveryUnavailableIntegrationTest extends IntegrationTestSupport {
  @Test
  void missingAImplementationRejectsRewardReadsIncludingCsv() throws Exception {
    var principal = new LoginMember(1, "test@test.local", "test", "USER", "x");
    for (String path :
        java.util.List.of(
            "/rewards/groups", "/rewards?minAmount=1000", "/rewards.csv?minAmount=1000"))
      mvc.perform(get("/api/manage/projects/1" + path).with(user(principal)))
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.code").value("BUSY"));
  }

  @Test
  void missingAImplementationRejectsAllMutationsWithoutRecords() throws Exception {
    long before = count("SELECT count(*) FROM delivery", Map.of());
    long logs = count("SELECT count(*) FROM email_log", Map.of());
    var principal = new LoginMember(1, "test@test.local", "test", "USER", "x");
    var requests =
        java.util.List.of(
            post("/api/manage/projects/1/rewards/bulk")
                .header("Idempotency-Key", "outage-bulk")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"minAmount\":1000,\"codes\":[\"code\"]}"),
            post("/api/manage/projects/1/rewards/bulk-direct")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"minAmount\":1000,\"pledgeIds\":[1]}"),
            post("/api/manage/projects/1/rewards")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"pledgeId\":1,\"minAmount\":1000,\"method\":\"EMAIL\",\"codeUrl\":\"code\"}"),
            post("/api/manage/projects/1/rewards/1/resend"),
            put("/api/manage/projects/1/rewards/1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"codeUrl\":\"code\",\"resend\":false}"));
    for (var request : requests)
      mvc.perform(request.with(user(principal)).with(csrf()))
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.code").value("BUSY"));
    assertThat(count("SELECT count(*) FROM delivery", Map.of())).isEqualTo(before);
    assertThat(count("SELECT count(*) FROM email_log", Map.of())).isEqualTo(logs);
  }
}
