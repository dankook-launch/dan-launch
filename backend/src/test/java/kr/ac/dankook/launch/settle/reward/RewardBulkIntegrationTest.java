package kr.ac.dankook.launch.settle.reward;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.OffsetDateTime;
import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.BoundRequestService;
import kr.ac.dankook.launch.pledge.*;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.support.*;
import kr.ac.dankook.launch.team.TeamService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;

@Import(Fixtures.class)
class RewardBulkIntegrationTest extends IntegrationTestSupport {
  @Autowired Fixtures f;
  @Autowired RewardBulkService bulk;
  @Autowired BoundRequestService requests;
  @Autowired RewardDeliveryService individual;
  @Autowired PledgeFacade pledges;
  @Autowired ClosingService closing;
  @Autowired TeamService teams;

  record Setup(long actor, long team, long project, List<Long> pledges) {}

  String key() {
    return UUID.randomUUID().toString();
  }

  Setup fixture(int count, boolean closed) {
    long actor = f.member(), team = f.team(actor);
    long project =
        f.ongoingProject(
            team,
            1000,
            "CUMULATIVE",
            OffsetDateTime.now().plusDays(1),
            List.of(new Fixtures.BenefitSpec(1000, "코드", null)));
    long supporter = f.memberWithBalance(count * 2000L);
    jdbc.update(
        "UPDATE member SET email=:email WHERE member_id=:id",
        Map.of("id", supporter, "email", key() + "+fail@test.local"));
    List<Long> ids = new ArrayList<>();
    for (int i = 0; i < count; i++)
      ids.add(
          pledges
              .pledge(
                  new PledgeTxService.PledgeCommand(
                      supporter, project, 2000, List.of(1000L), key()))
              .pledgeId());
    Setup s = new Setup(actor, team, project, ids);
    if (closed) close(s);
    return s;
  }

  void close(Setup s) {
    jdbc.update(
        "UPDATE project SET end_at=clock_timestamp()-interval '1 second' WHERE project_id=:id",
        Map.of("id", s.project()));
    closing.closeDueProjects();
  }

  RewardBulkService.Input input(String... codes) {
    return new RewardBulkService.Input(1000, List.of(codes));
  }

  RewardBulkService.Result run(Setup s, String key, RewardBulkService.Input input) {
    return bulk.assign(s.actor(), s.project(), key, input);
  }

  long deliveries(Setup s) {
    return count("SELECT COUNT(*) FROM delivery WHERE project_id=:id", Map.of("id", s.project()));
  }

  long logs(Setup s) {
    return count(
        "SELECT COUNT(*) FROM email_log e JOIN delivery d USING(delivery_id) WHERE"
            + " d.project_id=:id",
        Map.of("id", s.project()));
  }

  void error(Runnable action, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            BusinessException.class, e -> assertThat(e.code().name()).isEqualTo(code));
  }

  @AfterEach
  void integrity() throws Exception {
    assertIntegrity();
  }

  @Test
  void TS10FiveCodesNewOperationSkipsAllAndSameKeyReplaysFirstResult() {
    var s = fixture(5, true);
    var firstKey = key();
    var codes = input("TS10-1", "TS10-2", "TS10-3", "TS10-4", "TS10-5");
    assertThat(run(s, firstKey, codes)).isEqualTo(new RewardBulkService.Result(5, 0, 0));
    assertThat(run(s, key(), codes)).isEqualTo(new RewardBulkService.Result(0, 5, 5));
    assertThat(run(s, firstKey, codes)).isEqualTo(new RewardBulkService.Result(5, 0, 0));
    assertThat(deliveries(s)).isEqualTo(5);
    assertThat(logs(s)).isEqualTo(5);
  }

  @Test
  void firstResultReplayNewWorkAndFailedMailDoNotConsumeCodesAgain() {
    var s = fixture(3, true);
    var key = key();
    var in = input(" first ", "same", "same", "unused");
    assertThat(run(s, key, in)).isEqualTo(new RewardBulkService.Result(3, 0, 1));
    assertThat(run(s, key, in)).isEqualTo(new RewardBulkService.Result(3, 0, 1));
    assertThat(run(s, key(), in)).isEqualTo(new RewardBulkService.Result(0, 3, 4));
    assertThat(deliveries(s)).isEqualTo(3);
    assertThat(logs(s)).isEqualTo(3);
    assertThat(
            jdbc.queryForList(
                "SELECT code_url FROM delivery WHERE project_id=:id ORDER BY pledge_id",
                Map.of("id", s.project()),
                String.class))
        .containsExactly(" first ", "same", "same");
    assertThat(
            count(
                "SELECT COUNT(*) FROM delivery WHERE project_id=:id AND status='FAILED'",
                Map.of("id", s.project())))
        .isEqualTo(3);
    long delivery =
        jdbc.queryForObject(
            "SELECT MIN(delivery_id) FROM delivery WHERE project_id=:id",
            Map.of("id", s.project()),
            Long.class);
    assertThat(individual.resend(s.actor(), s.project(), delivery).deliveryStatus())
        .isEqualTo("SENT");
    assertThat(run(s, key, in)).isEqualTo(new RewardBulkService.Result(3, 0, 1));
    assertThat(logs(s)).isEqualTo(4);
  }

  @Test
  void sameKeyConcurrentRequestsReturnIdenticalFirstResult() throws Exception {
    var s = fixture(3, true);
    var key = key();
    var in = input("a", "b", "c");
    var results = Concurrency.run(2, i -> () -> run(s, key, in));
    assertThat(results).allMatch(Concurrency.Result::ok);
    assertThat(results)
        .allSatisfy(r -> assertThat(r.value()).isEqualTo(new RewardBulkService.Result(3, 0, 0)));
    assertThat(deliveries(s)).isEqualTo(3);
    assertThat(logs(s)).isEqualTo(3);
  }

  @Test
  void changedInputCannotTakeOverDurableReservationOrCompletedKey() {
    var s = fixture(2, true);
    String key = key();
    var in = input("a", "b");
    requests.reserve(
        key, s.actor(), bulk.fingerprint(s.project(), in)); // process stops before business TX
    error(() -> run(s, key, input("b", "a")), "REQUEST_BODY_CHANGED");
    error(() -> run(s, key, input("a ", "b")), "REQUEST_BODY_CHANGED");
    error(
        () ->
            bulk.assign(
                s.actor(), s.project(), key, new RewardBulkService.Input(2000, List.of("a", "b"))),
        "REQUEST_BODY_CHANGED");
    assertThat(deliveries(s)).isZero();
    assertThat(run(s, key, in)).isEqualTo(new RewardBulkService.Result(2, 0, 0));
    error(() -> run(s, key, input("b", "a")), "REQUEST_BODY_CHANGED");
    var other = fixture(1, true);
    teams.add(other.actor(), other.team(), f.login(s.actor()).getUsername());
    error(() -> bulk.assign(s.actor(), other.project(), key, in), "REQUEST_BODY_CHANGED");
  }

  @Test
  void concurrentDifferentInputsOnlyOneBindingWins() throws Exception {
    var s = fixture(2, true);
    String key = key();
    var results = Concurrency.run(2, i -> () -> run(s, key, input(i == 0 ? "a" : "b")));
    assertThat(results.stream().filter(Concurrency.Result::ok).count()).isEqualTo(1);
    assertThat(results.stream().filter(r -> !r.ok()).findFirst().orElseThrow().error())
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.code().name()).isEqualTo("REQUEST_BODY_CHANGED"));
    assertThat(deliveries(s)).isEqualTo(1);
  }

  @Test
  void terminalFailureReplaysAfterProjectBecomesEligibleAndKeepsBinding() {
    var s = fixture(1, false);
    String key = key();
    var in = input("a");
    error(() -> run(s, key, in), "REWARD_NOT_ALLOWED");
    close(s);
    error(() -> run(s, key, in), "REWARD_NOT_ALLOWED");
    error(() -> run(s, key, input("b")), "REQUEST_BODY_CHANGED");
    assertThat(deliveries(s)).isZero();
    assertThat(run(s, key(), in).assigned()).isEqualTo(1);
  }

  @Test
  void databaseFailureRollsBackAllWritesAndSameInputRecovers() {
    var s = fixture(3, true);
    String key = key();
    var in = input("a", "b", "c");
    String fn = "q3_fail_" + s.project();
    jdbc.getJdbcTemplate()
        .execute(
            "CREATE FUNCTION "
                + fn
                + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.project_id="
                + s.project()
                + " AND NEW.pledge_id="
                + s.pledges().get(1)
                + " THEN RAISE EXCEPTION 'injected failure'; END IF; RETURN NEW; END $$");
    jdbc.getJdbcTemplate()
        .execute(
            "CREATE TRIGGER "
                + fn
                + " BEFORE INSERT ON delivery FOR EACH ROW EXECUTE FUNCTION "
                + fn
                + "()");
    try {
      error(() -> run(s, key, in), "BUSY");
      assertThat(deliveries(s)).isZero();
      assertThat(logs(s)).isZero();
      assertThat(
              count("SELECT COUNT(*) FROM reward_batch WHERE request_key=:key", Map.of("key", key)))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "SELECT status FROM request_key WHERE request_key=:key",
                  Map.of("key", key),
                  String.class))
          .isEqualTo("PROCESSING");
      error(() -> run(s, key, input("other")), "REQUEST_BODY_CHANGED");
    } finally {
      jdbc.getJdbcTemplate().execute("DROP TRIGGER " + fn + " ON delivery");
      jdbc.getJdbcTemplate().execute("DROP FUNCTION " + fn + "()");
    }
    assertThat(run(s, key, in).assigned()).isEqualTo(3);
    assertThat(logs(s)).isEqualTo(3);
  }

  @Test
  void otherActorAndLegacyActionCannotReplayAndLeavingRevokesAccess() {
    var s = fixture(1, true);
    long next = f.member();
    teams.add(s.actor(), s.team(), f.login(next).getUsername());
    String key = key();
    var in = input("a");
    run(s, key, in);
    error(() -> bulk.assign(next, s.project(), key, in), "REQUEST_KEY_MISMATCH");
    long charged = f.memberWithBalance(1000);
    teams.add(s.actor(), s.team(), f.login(charged).getUsername());
    String old =
        jdbc.queryForObject(
            "SELECT request_key FROM request_key WHERE member_id=:id AND action='CHARGE'",
            Map.of("id", charged),
            String.class);
    error(() -> bulk.assign(charged, s.project(), old, in), "REQUEST_KEY_MISMATCH");
    teams.delegate(s.actor(), s.team(), next);
    teams.leave(s.actor(), s.team());
    error(() -> run(s, key, in), "FORBIDDEN");
  }

  @Test
  void racingBulkAndIndividualDirectNeverOverwriteOrDuplicate() throws Exception {
    var s = fixture(3, true);
    var results =
        Concurrency.<Object>run(
            2,
            i ->
                i == 0
                    ? () -> run(s, key(), input("a", "b", "c"))
                    : () ->
                        individual.bulkDirect(
                            s.actor(),
                            s.project(),
                            new RewardDeliveryViews.BulkDirect(1000, s.pledges().reversed())));
    assertThat(results).allMatch(Concurrency.Result::ok);
    assertThat(deliveries(s)).isEqualTo(3);
    var assigned = (RewardBulkService.Result) results.getFirst().value();
    assertThat(assigned.assigned() + assigned.skipped()).isEqualTo(3);
    assertThat(logs(s)).isEqualTo(assigned.assigned());
  }

  @Test
  void httpValidationAuthenticationAuthorizationAndReplay() throws Exception {
    var s = fixture(1, true);
    String url = "/api/manage/projects/" + s.project() + "/rewards/bulk", key = key();
    mvc.perform(
            post(url)
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"minAmount\":1000,\"codes\":[\"a\"]}"))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post(url)
                .with(user(f.login(s.actor())))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            post(url)
                .with(user(f.login(s.actor())))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(input("a"))))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post(url)
                .with(user(f.login(f.member())))
                .with(csrf())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(input("a"))))
        .andExpect(status().isForbidden());
    for (int i = 0; i < 2; i++)
      mvc.perform(
              post(url)
                  .with(user(f.login(s.actor())))
                  .with(csrf())
                  .header("Idempotency-Key", key)
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(om.writeValueAsString(input("a"))))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.assigned").value(1));
    mvc.perform(
            post(url)
                .with(user(f.login(s.actor())))
                .with(csrf())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(om.writeValueAsString(input("b"))))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("REQUEST_BODY_CHANGED"));
  }

  @Test
  void invalidInputsDoNotReserveKeys() {
    var s = fixture(1, true);
    for (var in :
        List.of(
            input(),
            input(" "),
            input("x".repeat(501)),
            new RewardBulkService.Input(1000, Collections.nCopies(1001, "a")))) {
      String key = key();
      error(() -> run(s, key, in), "INVALID_INPUT");
      assertThat(
              count("SELECT COUNT(*) FROM request_key WHERE request_key=:key", Map.of("key", key)))
          .isZero();
    }
  }
}
