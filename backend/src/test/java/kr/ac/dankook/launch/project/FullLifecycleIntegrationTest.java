package kr.ac.dankook.launch.project;

import static org.assertj.core.api.Assertions.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.pledge.*;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.settle.refund.RefundBatchService;
import kr.ac.dankook.launch.settle.reward.*;
import kr.ac.dankook.launch.settle.settlement.*;
import kr.ac.dankook.launch.support.*;
import kr.ac.dankook.launch.team.TeamService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/** No A/B/C/D port doubles. Only the clock boundary is moved directly in the test database. */
@Import(Fixtures.class)
class FullLifecycleIntegrationTest extends IntegrationTestSupport {
  @Autowired Fixtures f;
  @Autowired ProjectService projects;
  @Autowired ReviewService reviews;
  @Autowired ProjectStartService start;
  @Autowired BenefitEditService benefits;
  @Autowired TeamService teams;
  @Autowired WalletService wallets;
  @Autowired PledgeFacade pledges;
  @Autowired CancelFacade cancels;
  @Autowired ClosingService closing;
  @Autowired SettlementService settlements;
  @Autowired TeamSettlementQueryService settlementView;
  @Autowired RefundBatchService refunds;
  @Autowired RewardDeliveryService rewards;

  @AfterEach
  void integrity() throws Exception {
    assertIntegrity();
  }

  record Setup(long leader, long team, long project) {}

  Setup approved(long goal) {
    return approved(goal, 10);
  }

  Setup approved(long goal, int capacity) {
    long leader = f.memberWithBalance(30000), team = f.team(leader);
    var form =
        new ProjectForm(
            "전체 연동",
            "실제 A/B/C/D",
            "DIGITAL",
            "https://example.test/image",
            "https://example.test/video",
            null,
            "문제와 해결",
            "베타",
            goal,
            OffsetDateTime.now().minusDays(1).withNano(0),
            OffsetDateTime.now().plusDays(1).withNano(0),
            LocalDate.now().plusDays(30),
            "CUMULATIVE");
    long project = projects.create(leader, team, form);
    benefits.replace(
        leader,
        project,
        List.of(
            new PledgeViews.BenefitInput(3000L, "혜택 1", "내용", null),
            new PledgeViews.BenefitInput(10000L, "혜택 2", "내용", null),
            new PledgeViews.BenefitInput(20000L, "혜택 3", "내용", capacity)));
    reviews.request(leader, project);
    reviews.decide(f.login(f.admin()), project, "APPROVED", null);
    return new Setup(leader, team, project);
  }

  PledgeViews.PledgeResult pledge(long member, long project, long amount) {
    return pledges.pledge(
        new PledgeTxService.PledgeCommand(
            member, project, amount, List.of(3000L, 10000L, 20000L), UUID.randomUUID().toString()));
  }

  long balance(long member) {
    return wallets.balanceOf(wallets.memberWalletId(member));
  }

  void expire(long project) {
    jdbc.update(
        "UPDATE project SET end_at=clock_timestamp()-interval '1 second' WHERE project_id=:id",
        Map.of("id", project));
  }

  String state(long project) {
    return projects
        .get(
            count(
                "SELECT tm.member_id FROM team_member tm JOIN project p USING(team_id) WHERE"
                    + " p.project_id=:id AND tm.status='ACTIVE' AND tm.role='LEADER'",
                Map.of("id", project)),
            project)
        .status();
  }

  @Test
  void successPaysCurrentLeaderThenReleaseAndRewardsUseActualMembership() {
    var s = approved(150000);
    start.startDueProjects();
    long successor = f.member();
    teams.add(s.leader(), s.team(), f.login(successor).getUsername());
    long supporter = f.memberWithBalance(180000);
    var first = pledge(supporter, s.project(), 60000);
    pledge(supporter, s.project(), 60000);
    pledge(supporter, s.project(), 60000);
    expire(s.project());
    closing.closeDueProjects();
    teams.delegate(s.leader(), s.team(), successor);
    long settlement =
        count(
            "SELECT settlement_id FROM settlement WHERE project_id=:id", Map.of("id", s.project()));
    assertThat(settlements.retry(settlement).status()).isEqualTo("PAID");
    assertThat(balance(successor)).isEqualTo(169200);
    assertThat(balance(s.leader())).isEqualTo(20000);
    var view = settlementView.get(successor, s.project());
    assertThat(view.confirmedAmount()).isEqualTo(180000);
    assertThat(view.settlement().feeAmount()).isEqualTo(10800);
    assertThatThrownBy(() -> projects.release(s.leader(), s.project(), null))
        .isInstanceOf(BusinessException.class);
    assertThat(projects.release(successor, s.project(), "https://example.test/release").status())
        .isEqualTo("RELEASED");
    var input =
        new RewardDeliveryViews.Create(
            first.pledgeId(),
            20000,
            RewardDeliveryViews.Method.EMAIL,
            "https://example.test/reward",
            "실제 연동");
    var sent = rewards.create(s.leader(), s.project(), input);
    assertThat(sent.deliveryStatus()).isEqualTo("SENT");
    assertThatThrownBy(() -> rewards.create(s.leader(), s.project(), input))
        .isInstanceOf(BusinessException.class);
    teams.leave(s.leader(), s.team());
    assertThatThrownBy(() -> rewards.resend(s.leader(), s.project(), sent.deliveryId()))
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.code()).isEqualTo(CommonErrorCode.FORBIDDEN));
    assertThatThrownBy(() -> settlementView.get(s.leader(), s.project()))
        .isInstanceOf(BusinessException.class);
    assertThat(
            count(
                "SELECT count(*) FROM transfer t JOIN settlement st ON"
                    + " st.settlement_id=t.settlement_id WHERE st.project_id=:id",
                Map.of("id", s.project())))
        .isEqualTo(2);
    assertThat(wallets.balanceOf(wallets.projectWalletId(s.project()))).isZero();
  }

  @Test
  void cancellationRestoresSeatsAndFailedFundingRefundsOnlyRemainingPledges() {
    var s = approved(200000);
    start.startDueProjects();
    long supporter = f.memberWithBalance(180000);
    var canceled = pledge(supporter, s.project(), 60000);
    pledge(supporter, s.project(), 60000);
    pledge(supporter, s.project(), 60000);
    cancels.cancel(
        new CancelTxService.CancelCommand(
            supporter, canceled.pledgeId(), UUID.randomUUID().toString()));
    assertThat(balance(supporter)).isEqualTo(60000);
    assertThat(
            count(
                "SELECT remaining FROM benefit WHERE project_id=:id AND min_amount=20000",
                Map.of("id", s.project())))
        .isEqualTo(8);
    expire(s.project());
    closing.closeDueProjects();
    refunds.run(s.project(), true);
    assertThat(state(s.project())).isEqualTo("FAILED");
    assertThat(balance(supporter)).isEqualTo(180000);
    assertThat(balance(s.leader())).isEqualTo(20000);
    assertThat(
            count(
                "SELECT count(*) FROM refund r JOIN payment p ON p.payment_id=r.payment_id JOIN"
                    + " pledge pl ON pl.pledge_id=p.pledge_id WHERE pl.project_id=:id AND"
                    + " r.status='DONE'",
                Map.of("id", s.project())))
        .isEqualTo(3);
    assertThat(
            count(
                "SELECT count(*) FROM settlement WHERE project_id=:id", Map.of("id", s.project())))
        .isZero();
    assertThatThrownBy(() -> projects.release(s.leader(), s.project(), null))
        .isInstanceOf(BusinessException.class);
    assertThat(wallets.balanceOf(wallets.projectWalletId(s.project()))).isZero();
  }

  @Test
  void failedCancellationReplayKeepsFullPublicErrorCode() {
    var s = approved(100000);
    start.startDueProjects();
    long member = f.memberWithBalance(30000);
    var pledge = pledge(member, s.project(), 25000);
    expire(s.project());
    var command =
        new CancelTxService.CancelCommand(member, pledge.pledgeId(), UUID.randomUUID().toString());
    for (int i = 0; i < 2; i++)
      assertThatThrownBy(() -> cancels.cancel(command))
          .isInstanceOfSatisfying(
              BusinessException.class,
              e -> assertThat(e.code().name()).isEqualTo("PLEDGE_NOT_CANCELABLE"));
    assertThat(balance(member)).isEqualTo(5000);
    assertThat(
            count(
                "SELECT count(*) FROM refund r JOIN payment p USING(payment_id) WHERE"
                    + " p.pledge_id=:id",
                Map.of("id", pledge.pledgeId())))
        .isZero();
  }

  @Test
  void lastSeatCompetitionUsesRealAProjectAndRealFinancialPorts() throws Exception {
    var s = approved(100000, 1);
    start.startDueProjects();
    long first = f.memberWithBalance(30000), second = f.memberWithBalance(30000);
    var result = Concurrency.run(2, i -> () -> pledge(i == 0 ? first : second, s.project(), 25000));
    assertThat(result.stream().filter(Concurrency.Result::ok).count()).isOne();
    assertThat(result.stream().filter(r -> !r.ok()).findFirst().orElseThrow().error())
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.code()).isEqualTo(PledgeErrorCode.BENEFIT_CHANGED));
    assertThat(balance(first) + balance(second)).isEqualTo(35000);
    assertThat(count("SELECT count(*) FROM pledge WHERE project_id=:id", Map.of("id", s.project())))
        .isOne();
    assertThat(
            count(
                "SELECT remaining FROM benefit WHERE project_id=:id AND min_amount=20000",
                Map.of("id", s.project())))
        .isZero();
  }

  @Test
  void schedulerSkipsLockedProjectThenRetries() throws Exception {
    var s = approved(100000);
    var locked = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    try (var executor = Executors.newSingleThreadExecutor()) {
      var held =
          executor.submit(
              () ->
                  tx.execute(
                      status -> {
                        jdbc.queryForObject(
                            "SELECT project_id FROM project WHERE project_id=:id FOR UPDATE",
                            Map.of("id", s.project()),
                            Long.class);
                        locked.countDown();
                        try {
                          if (!release.await(10, TimeUnit.SECONDS))
                            throw new IllegalStateException("test timed out");
                        } catch (InterruptedException e) {
                          Thread.currentThread().interrupt();
                          throw new IllegalStateException(e);
                        }
                        return true;
                      }));
      try {
        assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
        start.startDueProjects();
        assertThat(state(s.project())).isEqualTo("APPROVED");
      } finally {
        release.countDown();
      }
      assertThat(held.get(5, TimeUnit.SECONDS)).isTrue();
    }
    start.startDueProjects();
    assertThat(state(s.project())).isEqualTo("ONGOING");
  }

  @Test
  void schedulerRollsBackFailedWalletAndContinuesOtherProjects() {
    var failed = approved(100000);
    var next = approved(100000);
    // Scope the injected database failure to this project, and always remove it.
    jdbc.getJdbcTemplate()
        .execute(
            "ALTER TABLE wallet ADD CONSTRAINT test_a_start_guard CHECK(project_id IS DISTINCT FROM"
                + " "
                + failed.project()
                + ")");
    try {
      start.startDueProjects();
      assertThat(state(failed.project())).isEqualTo("APPROVED");
      assertThat(
              count(
                  "SELECT count(*) FROM wallet WHERE project_id=:id",
                  Map.of("id", failed.project())))
          .isZero();
      assertThat(state(next.project())).isEqualTo("ONGOING");
    } finally {
      jdbc.getJdbcTemplate().execute("ALTER TABLE wallet DROP CONSTRAINT test_a_start_guard");
    }
    start.startDueProjects();
    assertThat(state(failed.project())).isEqualTo("ONGOING");
  }
}
