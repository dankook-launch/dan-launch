package kr.ac.dankook.launch.project;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.pledge.*;
import kr.ac.dankook.launch.settle.FaultInjector;
import kr.ac.dankook.launch.support.*;
import kr.ac.dankook.launch.team.TeamService;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;

@Import({Fixtures.class, ProjectReviewIntegrationTest.Faults.class})
class ProjectReviewIntegrationTest extends IntegrationTestSupport {
  @Autowired Fixtures f;
  @Autowired ProjectService projects;
  @Autowired ReviewService reviews;
  @Autowired ProjectStartService start;
  @Autowired NoticeService notices;
  @Autowired TeamService teams;
  @Autowired WalletService wallets;
  @Autowired BenefitEditService benefits;
  @Autowired RefundFailure faults;

  @TestConfiguration
  static class Faults {
    @Bean
    @Primary
    RefundFailure reviewRefundFaults() {
      return new RefundFailure();
    }
  }

  static class RefundFailure implements FaultInjector {
    final Set<Long> payments = ConcurrentHashMap.newKeySet();

    public void beforeRefund(long r, long p) {
      if (payments.remove(p)) throw new IllegalStateException("injected refund failure");
    }

    public void beforePayout(long id) {}
  }

  @AfterEach
  void integrity() throws Exception {
    assertIntegrity();
  }

  ProjectForm form() {
    return new ProjectForm(
        "테스트 프로젝트",
        "소개",
        "DIGITAL",
        "https://example.test/image",
        "https://example.test/video",
        null,
        "문제와 해결",
        "베타",
        10000L,
        OffsetDateTime.now().minusHours(1).withNano(0),
        OffsetDateTime.now().plusDays(2).withNano(0),
        LocalDate.now().plusDays(30),
        "CUMULATIVE");
  }

  ProjectForm change(ProjectForm form, String key, Object value) {
    Map<String, Object> map =
        om.convertValue(
            form, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
    map.put(key, value);
    return om.convertValue(map, ProjectForm.class);
  }

  record Setup(long leader, long team, long project) {}

  Setup setup(long balance, boolean withBenefits) {
    long leader = f.memberWithBalance(balance),
        team = f.team(leader),
        project = projects.create(leader, team, form());
    if (withBenefits)
      benefits.replace(
          leader, project, List.of(new PledgeViews.BenefitInput(1000L, "기본 혜택", "설명", null)));
    return new Setup(leader, team, project);
  }

  long countFor(String table, String column, long id) {
    return count("SELECT count(*) FROM " + table + " WHERE " + column + "=:id", Map.of("id", id));
  }

  long balance(long member) {
    return wallets.balanceOf(wallets.memberWalletId(member));
  }

  String projectStatus(long project) {
    return jdbc.queryForObject(
        "SELECT status FROM project WHERE project_id=:id", Map.of("id", project), String.class);
  }

  @Test
  void createAndManageApiValidateDatesUrlsAndExposeContract() throws Exception {
    long leader = f.member(), team = f.team(leader);
    var response =
        mvc.perform(
                post("/api/teams/{id}/projects", team)
                    .with(user(f.login(leader)))
                    .with(csrf())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(om.writeValueAsString(form())))
            .andExpect(status().isCreated())
            .andReturn();
    long id = om.readTree(response.getResponse().getContentAsString()).get("projectId").asLong();
    mvc.perform(get("/api/manage/projects/{id}", id).with(user(f.login(leader))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("DRAFT"))
        .andExpect(jsonPath("$.myRole").value("LEADER"))
        .andExpect(jsonPath("$.canRequestReview").value(true))
        .andExpect(jsonPath("$.regFeeAmount").value(10000))
        .andExpect(jsonPath("$.editableFields.length()").value(13));
    var invalid = change(form(), "imageUrl", "javascript:alert(1)");
    mvc.perform(
            put("/api/manage/projects/{id}", id)
                .with(user(f.login(leader)))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(invalid)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.imageUrl").exists());
    var period = change(form(), "endAt", OffsetDateTime.now().plusYears(2).toString());
    mvc.perform(
            put("/api/manage/projects/{id}", id)
                .with(user(f.login(leader)))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(period)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.endAt").exists());
    assertThat(projects.list(leader, team)).hasSize(1);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "DRAFT",
        "IN_REVIEW",
        "REJECTED",
        "APPROVED",
        "ONGOING",
        "SUCCEEDED",
        "FAILED",
        "RELEASED"
      })
  void everyStatusAllowsOnlyPolicyFieldsAndRejectedUpdateChangesNothing(String state) {
    var s = setup(0, false);
    boolean judged = Set.of("SUCCEEDED", "FAILED", "RELEASED").contains(state);
    jdbc.update(
        "UPDATE project SET"
            + " status=:state,confirmed_amount=:amount,judged_at=:judged,released_at=:released"
            + " WHERE project_id=:id",
        new org.springframework.jdbc.core.namedparam.MapSqlParameterSource()
            .addValue("id", s.project())
            .addValue("state", state)
            .addValue("amount", judged ? 0L : null)
            .addValue("judged", judged ? OffsetDateTime.now() : null)
            .addValue("released", state.equals("RELEASED") ? OffsetDateTime.now() : null));
    var before = projects.get(s.leader(), s.project());
    Map<String, Object> alternatives = new LinkedHashMap<>(ProjectEditPolicy.values(before.form()));
    alternatives.put("name", "다른 이름");
    alternatives.put("tagline", "다른 소개");
    alternatives.put("category", "EVENT");
    alternatives.put("imageUrl", "https://example.test/other");
    alternatives.put("videoUrl", "https://example.test/other");
    alternatives.put("demoUrl", "https://example.test/demo");
    alternatives.put("problemDescription", "변경 내용");
    alternatives.put("progressStage", "완료");
    alternatives.put("goalAmount", 20000L);
    alternatives.put("startAt", before.form().startAt().minusHours(1).toString());
    alternatives.put("endAt", before.form().endAt().plusHours(1).toString());
    alternatives.put("releaseDueDate", before.form().releaseDueDate().plusDays(1).toString());
    alternatives.put("benefitPolicy", "SINGLE");
    for (var entry : alternatives.entrySet()) {
      var current = projects.get(s.leader(), s.project()).form();
      var changed = change(current, entry.getKey(), entry.getValue());
      if (ProjectEditPolicy.editableFields(state).contains(entry.getKey()))
        assertThat(projects.update(s.leader(), s.project(), changed).form())
            .usingRecursiveComparison()
            .withComparatorForType(OffsetDateTime.timeLineOrder(), OffsetDateTime.class)
            .isEqualTo(changed);
      else {
        assertThatThrownBy(() -> projects.update(s.leader(), s.project(), changed))
            .isInstanceOfSatisfying(
                BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(ProjectErrorCode.PROJECT_FIELD_LOCKED));
        assertThat(projects.get(s.leader(), s.project()).form()).isEqualTo(current);
      }
    }
  }

  @Test
  void missingBenefitsAndInsufficientBalanceRollBackReviewAndPayment() throws Exception {
    var s = setup(0, false);
    mvc.perform(
            post("/api/manage/projects/{id}/review-request", s.project())
                .with(user(f.login(s.leader())))
                .with(csrf()))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.details.missing[0]").exists());
    benefits.replace(
        s.leader(), s.project(), List.of(new PledgeViews.BenefitInput(1000L, "혜택", "내용", null)));
    mvc.perform(
            post("/api/manage/projects/{id}/review-request", s.project())
                .with(user(f.login(s.leader())))
                .with(csrf()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INSUFFICIENT_BALANCE"));
    assertThat(projectStatus(s.project())).isEqualTo("DRAFT");
    assertThat(countFor("review", "project_id", s.project())).isZero();
    assertThat(countFor("payment", "project_id", s.project())).isZero();
    assertThat(balance(s.leader())).isZero();
  }

  @Test
  void ts12ConcurrentReviewChargesExactlyOnce() throws Exception {
    var s = setup(30000, true);
    var results = Concurrency.run(2, i -> () -> reviews.request(s.leader(), s.project()));
    assertThat(results.stream().filter(Concurrency.Result::ok).count()).isOne();
    assertThat(balance(s.leader())).isEqualTo(20000);
    assertThat(countFor("review", "project_id", s.project())).isOne();
    assertThat(countFor("payment", "project_id", s.project())).isOne();
    assertThat(
            count(
                "SELECT count(*) FROM transfer t JOIN payment p ON p.payment_id=t.payment_id WHERE"
                    + " p.project_id=:id AND t.type='REG_FEE'",
                Map.of("id", s.project())))
        .isOne();
  }

  @Test
  void revisionResubmissionDoesNotChargeAndRejectionRefundsOriginalPayerAfterDelegation() {
    var s = setup(30000, true);
    long admin = f.admin(), next = f.member();
    assertThat(reviews.request(s.leader(), s.project()).regFeeCharged()).isTrue();
    assertThat(reviews.decide(f.login(admin), s.project(), "REVISION", "내용을 보완해 주세요").status())
        .isEqualTo("DRAFT");
    teams.add(s.leader(), s.team(), f.login(next).getUsername());
    teams.delegate(s.leader(), s.team(), next);
    assertThat(reviews.request(next, s.project())).isEqualTo(new ReviewService.Requested(2, false));
    assertThat(reviews.detail(f.login(admin), s.project()).regFeePayer().memberId())
        .isEqualTo(s.leader());
    assertThat(reviews.decide(f.login(admin), s.project(), "REJECTED", "요건 미충족").regFeeRefunded())
        .isTrue();
    assertThat(balance(s.leader())).isEqualTo(30000);
    assertThat(balance(next)).isZero();
    assertThat(reviews.histories(next, s.project())).hasSize(2);
    assertThatThrownBy(() -> reviews.decide(f.login(admin), s.project(), "REJECTED", "중복"))
        .isInstanceOf(BusinessException.class);
    assertThat(
            count(
                "SELECT count(*) FROM refund r JOIN payment p USING(payment_id) WHERE"
                    + " p.project_id=:id",
                Map.of("id", s.project())))
        .isOne();
  }

  @Test
  void refundFailureRollsBackDecisionStatusAndFinancialRows() {
    var s = setup(20000, true);
    long admin = f.admin();
    reviews.request(s.leader(), s.project());
    long payment =
        count("SELECT payment_id FROM payment WHERE project_id=:id", Map.of("id", s.project()));
    faults.payments.add(payment);
    assertThatThrownBy(() -> reviews.decide(f.login(admin), s.project(), "REJECTED", "반려"))
        .isInstanceOf(IllegalStateException.class);
    assertThat(projectStatus(s.project())).isEqualTo("IN_REVIEW");
    assertThat(reviews.histories(s.leader(), s.project()).getFirst().decision()).isNull();
    assertThat(countFor("refund", "payment_id", payment)).isZero();
    assertThat(balance(s.leader())).isEqualTo(10000);
    reviews.decide(f.login(admin), s.project(), "REJECTED", "반려");
    assertThat(balance(s.leader())).isEqualTo(20000);
  }

  @Test
  void ts11UnauthorizedRequestsDoNotChangeAnyRows() throws Exception {
    var s = setup(20000, true);
    long member = f.member(), outsider = f.member(), admin = f.admin();
    teams.add(s.leader(), s.team(), f.login(member).getUsername());
    mvc.perform(
            post("/api/manage/projects/{id}/review-request", s.project())
                .with(user(f.login(member)))
                .with(csrf()))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/teams/{id}/members", s.team())
                .with(user(f.login(member)))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(Map.of("email", f.login(outsider).getUsername()))))
        .andExpect(status().isForbidden());
    for (long actor : List.of(outsider, admin))
      mvc.perform(
              put("/api/manage/projects/{id}", s.project())
                  .with(user(f.login(actor)))
                  .with(csrf())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(om.writeValueAsString(change(form(), "name", "unauthorized"))))
          .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/admin/reviews/{id}/decision", s.project())
                .with(user(f.login(member)))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"APPROVED\"}"))
        .andExpect(status().isForbidden());
    assertThatThrownBy(() -> reviews.pending(f.login(member)))
        .isInstanceOf(BusinessException.class);
    assertThat(projectStatus(s.project())).isEqualTo("DRAFT");
    assertThat(projects.get(s.leader(), s.project()).form().name()).isEqualTo("테스트 프로젝트");
    assertThat(countFor("review", "project_id", s.project())).isZero();
    assertThat(countFor("payment", "project_id", s.project())).isZero();
    assertThat(balance(s.leader())).isEqualTo(20000);
    assertThat(countFor("team_member", "team_id", s.team())).isEqualTo(2);
  }

  @Test
  void adminReasonRequiredAndConcurrentDecisionHasOneWinner() throws Exception {
    var s = setup(20000, true);
    long admin = f.admin();
    reviews.request(s.leader(), s.project());
    mvc.perform(
            post("/api/admin/reviews/{id}/decision", s.project())
                .with(user(f.login(admin)))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"decision\":\"REJECTED\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.reason").exists());
    assertThat(reviews.pending(f.login(admin)))
        .extracting(ReviewService.Pending::projectId)
        .contains(s.project());
    var result =
        Concurrency.run(
            2,
            i ->
                () ->
                    reviews.decide(
                        f.login(admin), s.project(), i == 0 ? "APPROVED" : "REJECTED", "결정"));
    assertThat(result.stream().filter(Concurrency.Result::ok).count()).isOne();
    assertThat(reviews.pending(f.login(admin)))
        .extracting(ReviewService.Pending::projectId)
        .doesNotContain(s.project());
  }

  @Test
  void schedulerStartsDueProjectOnceAndCreatesRealCustodyWallet() throws Exception {
    var s = setup(20000, true);
    reviews.request(s.leader(), s.project());
    reviews.decide(f.login(f.admin()), s.project(), "APPROVED", null);
    assertThat(countFor("wallet", "project_id", s.project())).isZero();
    var result =
        Concurrency.run(
            2,
            i ->
                () -> {
                  start.startDueProjects();
                  return true;
                });
    assertThat(result).allMatch(Concurrency.Result::ok);
    assertThat(projectStatus(s.project())).isEqualTo("ONGOING");
    assertThat(countFor("wallet", "project_id", s.project())).isOne();
    assertThat(wallets.balanceOf(wallets.projectWalletId(s.project()))).isZero();
  }

  @Test
  void noticesRespectVisibilityAndReleaseRequiresSuccessAndCurrentLeader() throws Exception {
    var s = setup(0, false);
    long outsider = f.member();
    notices.create(s.leader(), s.project(), new NoticeService.Form("진행 소식", "첫 소식"));
    mvc.perform(get("/api/projects/{id}/notices", s.project())).andExpect(status().isNotFound());
    assertThat(notices.list(f.login(s.leader()), s.project())).hasSize(1);
    assertThat(notices.list(f.login(f.admin()), s.project())).hasSize(1);
    assertThatThrownBy(() -> projects.release(s.leader(), s.project(), null))
        .isInstanceOf(BusinessException.class);
    jdbc.update(
        "UPDATE project SET status='SUCCEEDED',confirmed_amount=0,judged_at=clock_timestamp() WHERE"
            + " project_id=:id",
        Map.of("id", s.project()));
    mvc.perform(get("/api/projects/{id}/notices", s.project()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].authorName").exists());
    assertThatThrownBy(() -> projects.release(outsider, s.project(), null))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> projects.release(s.leader(), s.project(), "javascript:alert(1)"))
        .isInstanceOf(InputValidationException.class);
    assertThat(projects.release(s.leader(), s.project(), "https://example.test/released").status())
        .isEqualTo("RELEASED");
    assertThat(projects.get(s.leader(), s.project()).releasedAt()).isNotNull();
  }
}
