package kr.ac.dankook.launch;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.common.web.RequestKeys;
import kr.ac.dankook.launch.member.AdminInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class PhaseZeroIntegrationTest {
  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired AdminInitializer initializer;
  @Autowired WalletService wallets;
  @Autowired LedgerService ledger;
  @Autowired TransactionTemplate tx;

  private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder csrfPost(
      String path) throws Exception {
    Cookie token =
        mvc.perform(get("/api/auth/me")).andReturn().getResponse().getCookie("XSRF-TOKEN");
    assertThat(token).isNotNull();
    return post(path).cookie(token).header("X-XSRF-TOKEN", token.getValue());
  }

  @Test
  void baselineAndAdminAreInitializedOnceWithConsistentWallets() throws Exception {
    initializer.run(new DefaultApplicationArguments());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND"
                    + " table_name<>'flyway_schema_history' AND table_type='BASE TABLE'",
                Integer.class))
        .isEqualTo(19);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM member WHERE role='ADMIN' AND privacy_consent_at IS NOT NULL",
                Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM wallet WHERE owner_type='MEMBER'", Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT password_hash FROM member WHERE role='ADMIN'", String.class))
        .startsWith("$2");
    String checks =
        new ClassPathResource("integrity.sql").getContentAsString(StandardCharsets.UTF_8);
    for (String sql : checks.split(";"))
      if (!sql.isBlank()) assertThat(jdbc.queryForList(sql)).isEmpty();
  }

  @Test
  void csrfLoginSessionRotationLogoutAndTokenRefresh() throws Exception {
    var anonymous =
        mvc.perform(get("/api/auth/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
            .andReturn();
    Cookie token = anonymous.getResponse().getCookie("XSRF-TOKEN");
    assertThat(token).isNotNull();
    String body = "{\"email\":\"admin@dankook.ac.kr\",\"password\":\"admin1234!\"}";
    mvc.perform(post("/api/auth/login").contentType("application/json").content(body))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/auth/login")
                .cookie(token)
                .header("X-XSRF-TOKEN", "wrong")
                .contentType("application/json")
                .content(body))
        .andExpect(status().isForbidden());
    MockHttpSession session = new MockHttpSession();
    String oldId = session.getId();
    mvc.perform(
            post("/api/auth/login")
                .session(session)
                .cookie(token)
                .header("X-XSRF-TOKEN", token.getValue())
                .contentType("application/json")
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.role").value("ADMIN"))
        .andExpect(jsonPath("$.passwordHash").doesNotExist());
    assertThat(session.getId()).isNotEqualTo(oldId);
    var me =
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk()).andReturn();
    Cookie newToken = me.getResponse().getCookie("XSRF-TOKEN");
    assertThat(newToken).isNotNull();
    mvc.perform(
            post("/api/auth/logout")
                .session(session)
                .cookie(newToken)
                .header("X-XSRF-TOKEN", newToken.getValue()))
        .andExpect(status().isNoContent());
    assertThat(session.isInvalid()).isTrue();
    mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
  }

  @Test
  void errorsAndAccessControlAreJson() throws Exception {
    mvc.perform(
            csrfPost("/api/auth/login")
                .contentType("application/json")
                .content("{\"email\":\"admin@dankook.ac.kr\",\"password\":\"wrong\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    mvc.perform(csrfPost("/api/auth/login").contentType("application/json").content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.email").exists());
    mvc.perform(get("/api/me/wallet")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/admin/reviews").with(user("user").roles("USER")))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    mvc.perform(get("/api/projects/nonexistent"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    mvc.perform(get("/api/unknown").with(user("user")))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith("application/json"));
    mvc.perform(get("/assets/missing.js")).andExpect(status().isNotFound());
  }

  @Test
  void temporaryWalletRequiresTransactionAndRollsBackWithMember() {
    assertThatThrownBy(() -> wallets.createMemberWallet(100L))
        .isInstanceOf(IllegalTransactionStateException.class);
    assertThatThrownBy(
            () ->
                tx.execute(
                    status -> {
                      Long id =
                          jdbc.queryForObject(
                              "INSERT INTO member(email,password_hash,name,privacy_consent_at)"
                                  + " VALUES"
                                  + " ('rollback@test.local','hash','test',clock_timestamp())"
                                  + " RETURNING member_id",
                              Long.class);
                      wallets.createMemberWallet(id);
                      throw new IllegalStateException("rollback");
                    }))
        .isInstanceOf(IllegalStateException.class);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM member WHERE email='rollback@test.local'", Integer.class))
        .isZero();
    assertThatThrownBy(
            () ->
                ledger.move(
                    TransferType.CHARGE,
                    null,
                    wallets.platformWalletId(),
                    1000,
                    TransferCause.payment(1)))
        .isInstanceOf(IllegalTransactionStateException.class);
  }

  @Test
  void requestKeysRejectInvalidCharactersAndLength() {
    assertThat(RequestKeys.require("abc-123")).isEqualTo("abc-123");
    for (String key : new String[] {null, "", "a".repeat(65), "bad key", "한글"})
      assertThatThrownBy(() -> RequestKeys.require(key)).isInstanceOf(BusinessException.class);
  }
}
