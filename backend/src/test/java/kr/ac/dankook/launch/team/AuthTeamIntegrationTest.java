package kr.ac.dankook.launch.team;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.OffsetDateTime;
import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.member.*;
import kr.ac.dankook.launch.support.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;

@Import(Fixtures.class)
class AuthTeamIntegrationTest extends IntegrationTestSupport {
  @Autowired Fixtures fixtures;
  @Autowired SignupService signup;
  @Autowired TeamService teams;
  @Autowired TeamAuthorization auth;
  @Autowired WalletService wallets;
  @Autowired kr.ac.dankook.launch.pledge.BenefitEditService benefits;

  @AfterEach
  void integrity() throws Exception {
    assertIntegrity();
  }

  String email(long id) {
    return fixtures.login(id).getUsername();
  }

  SignupRequest form(String email) {
    return new SignupRequest(email, "password123!", "password123!", "가입 회원", "컴퓨터", true, true);
  }

  @Test
  void signupNormalizesEmailCreatesWalletAndReturnsFieldErrors() throws Exception {
    String email = Fixtures.uniqueEmail();
    var response =
        mvc.perform(
                post("/api/auth/signup")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        om.writeValueAsString(form(" " + email.toUpperCase(Locale.ROOT) + " "))))
            .andExpect(status().isCreated())
            .andReturn();
    long id = om.readTree(response.getResponse().getContentAsString()).get("memberId").asLong();
    assertThat(wallets.balanceOf(wallets.memberWalletId(id))).isZero();
    assertThat(email(id)).isEqualTo(email);
    assertThat(
            count(
                "SELECT count(*) FROM member WHERE member_id=:id AND privacy_consent_at IS NOT NULL"
                    + " AND password_hash <> 'password123!'",
                Map.of("id", id)))
        .isOne();
    mvc.perform(
            post("/api/auth/signup")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(form(email))))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EMAIL_DUPLICATED"))
        .andExpect(jsonPath("$.fieldErrors.email").exists());
    assertThat(count("SELECT count(*) FROM member WHERE email=:email", Map.of("email", email)))
        .isOne();
  }

  @Test
  void invalidConsentPasswordAndCsrfNeverCreateMember() throws Exception {
    String email = Fixtures.uniqueEmail();
    var form = new SignupRequest(email, "password123!", "mismatch", "회원", null, false, true);
    mvc.perform(
            post("/api/auth/signup")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(form)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.agreements").exists())
        .andExpect(jsonPath("$.fieldErrors.passwordConfirm").exists());
    mvc.perform(
            post("/api/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(form(email))))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/auth/signup")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    om.writeValueAsString(
                        new SignupRequest(email, "short", "short", " ", null, true, true))))
        .andExpect(status().isBadRequest());
    assertThat(count("SELECT count(*) FROM member WHERE email=:email", Map.of("email", email)))
        .isZero();
  }

  @Test
  void concurrentSignupHasOneMemberAndWallet() throws Exception {
    String email = Fixtures.uniqueEmail();
    var result = Concurrency.run(2, i -> () -> signup.signup(form(email)));
    assertThat(result.stream().filter(Concurrency.Result::ok).count()).isOne();
    assertThat(result.stream().filter(r -> !r.ok()).findFirst().orElseThrow().error())
        .isInstanceOf(InputValidationException.class);
    assertThat(
            count(
                "SELECT count(*) FROM member m JOIN wallet w USING(member_id) WHERE m.email=:email",
                Map.of("email", email)))
        .isOne();
  }

  @Test
  void signupAndRealWalletRollBackTogether() {
    String email = Fixtures.uniqueEmail();
    long[] id = {0};
    assertThatThrownBy(
            () ->
                tx.execute(
                    status -> {
                      id[0] = signup.signup(form(email));
                      assertThat(wallets.memberWalletId(id[0])).isPositive();
                      throw new IllegalStateException("force rollback");
                    }))
        .isInstanceOf(IllegalStateException.class);
    assertThat(count("SELECT count(*) FROM member WHERE email=:email", Map.of("email", email)))
        .isZero();
    assertThat(count("SELECT count(*) FROM wallet WHERE member_id=:id", Map.of("id", id[0])))
        .isZero();
  }

  @Test
  void realBenefitServiceUsesAActiveMembershipAndRevokesOnRemoval() {
    long leader = fixtures.member(),
        member = fixtures.member(),
        admin = fixtures.admin(),
        team = fixtures.team(leader);
    teams.add(leader, team, email(member));
    long project =
        fixtures.ongoingProject(
            team, 1000, "CUMULATIVE", OffsetDateTime.now().plusDays(2), List.of());
    jdbc.update("UPDATE project SET status='DRAFT' WHERE project_id=:id", Map.of("id", project));
    var input =
        List.of(new kr.ac.dankook.launch.pledge.PledgeViews.BenefitInput(1000L, "혜택", "설명", 10));
    benefits.replace(member, project, input);
    assertThat(count("SELECT count(*) FROM benefit WHERE project_id=:id", Map.of("id", project)))
        .isOne();
    assertThatThrownBy(() -> benefits.replace(admin, project, List.of()))
        .isInstanceOf(BusinessException.class);
    teams.remove(leader, team, member);
    assertThatThrownBy(() -> benefits.get(member, project)).isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> benefits.replace(member, project, List.of()))
        .isInstanceOf(BusinessException.class);
    assertThat(count("SELECT count(*) FROM benefit WHERE project_id=:id", Map.of("id", project)))
        .isOne();
  }

  @Test
  void teamLifecycleRetainsHistoryAndRevokesPermissionsImmediately() {
    long leader = fixtures.member(), member = fixtures.member(), team = fixtures.team(leader);
    teams.add(leader, team, email(member));
    long project =
        fixtures.ongoingProject(
            team, 1000, "CUMULATIVE", OffsetDateTime.now().plusDays(2), List.of());
    assertThat(auth.requireProjectMember(member, project)).isEqualTo(team);
    assertThatThrownBy(() -> teams.leave(leader, team)).isInstanceOf(BusinessException.class);
    teams.delegate(leader, team, member);
    assertThat(auth.currentLeaderOf(team)).isEqualTo(member);
    assertThatThrownBy(() -> teams.add(leader, team, email(fixtures.member())))
        .isInstanceOf(BusinessException.class);
    teams.leave(leader, team);
    assertThat(auth.isActiveMember(leader, team)).isFalse();
    assertThatThrownBy(() -> auth.requireProjectMember(leader, project))
        .isInstanceOf(BusinessException.class);
    teams.add(member, team, email(leader));
    assertThat(teams.detail(leader, team).members().stream().filter(m -> m.memberId() == leader))
        .hasSize(2);
    teams.remove(member, team, leader);
    assertThat(teams.list(leader)).isEmpty();
    assertThat(auth.roleInProject(leader, project)).isEmpty();
  }

  @Test
  void duplicateAddAndConcurrentDelegationKeepExactlyOneActiveLeader() throws Exception {
    long leader = fixtures.member(),
        first = fixtures.member(),
        second = fixtures.member(),
        team = fixtures.team(leader);
    var add =
        Concurrency.run(
            2,
            i ->
                () -> {
                  teams.add(leader, team, email(first));
                  return true;
                });
    assertThat(add.stream().filter(Concurrency.Result::ok).count()).isOne();
    teams.add(leader, team, email(second));
    var result =
        Concurrency.run(
            2,
            i ->
                () -> {
                  teams.delegate(leader, team, i == 0 ? first : second);
                  return true;
                });
    assertThat(result.stream().filter(Concurrency.Result::ok).count()).isOne();
    assertThat(
            count(
                "SELECT count(*) FROM team_member WHERE team_id=:id AND status='ACTIVE' AND"
                    + " role='LEADER'",
                Map.of("id", team)))
        .isOne();
  }

  @Test
  void invalidDelegationRollsBackAndAdminCannotBypassMembership() throws Exception {
    long leader = fixtures.member(),
        admin = fixtures.admin(),
        member = fixtures.member(),
        team = fixtures.team(leader);
    assertThatThrownBy(() -> teams.delegate(leader, team, member))
        .isInstanceOf(BusinessException.class);
    assertThat(auth.currentLeaderOf(team)).isEqualTo(leader);
    mvc.perform(get("/api/teams/{id}", team).with(user(fixtures.login(admin))))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/teams/{id}/members", team)
                .with(user(fixtures.login(admin)))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(Map.of("email", email(member)))))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/teams")).andExpect(status().isUnauthorized());
    assertThat(count("SELECT count(*) FROM team_member WHERE team_id=:id", Map.of("id", team)))
        .isOne();
  }

  @Test
  void realSessionLoginMeLogoutAndBadPassword() throws Exception {
    long member = fixtures.member();
    mvc.perform(
            post("/api/auth/login")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    om.writeValueAsString(Map.of("email", email(member), "password", "wrong"))))
        .andExpect(status().isUnauthorized());
    var login =
        mvc.perform(
                post("/api/auth/login")
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        om.writeValueAsString(
                            Map.of("email", email(member), "password", "test1234!"))))
            .andExpect(status().isOk())
            .andReturn();
    var session =
        (org.springframework.mock.web.MockHttpSession) login.getRequest().getSession(false);
    mvc.perform(get("/api/auth/me").session(session))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.memberId").value(member));
    mvc.perform(post("/api/auth/logout").session(session).with(csrf()))
        .andExpect(status().isNoContent());
    assertThat(session.isInvalid()).isTrue();
  }
}
