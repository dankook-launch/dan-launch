package kr.ac.dankook.launch.settle.demo;

import java.sql.Connection;
import java.time.*;
import java.util.*;
import javax.sql.DataSource;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.member.*;
import kr.ac.dankook.launch.pledge.*;
import kr.ac.dankook.launch.project.*;
import kr.ac.dankook.launch.team.TeamService;
import kr.ac.dankook.launch.wallet.ChargeFacade;
import org.slf4j.*;
import org.springframework.boot.*;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** D.6 service-only seeding. Never resets an existing database or bypasses the ledger. */
@Component
@Profile("demo")
public class DemoDataLoader implements ApplicationRunner {
  private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);
  private final DataSource dataSource;
  private final NamedParameterJdbcTemplate jdbc;
  private final AdminInitializer admin;
  private final SignupService signup;
  private final TeamService teams;
  private final ProjectService projects;
  private final BenefitEditService benefits;
  private final ReviewService reviews;
  private final ProjectStartService starts;
  private final ChargeFacade charges;
  private final PledgeFacade pledges;

  public DemoDataLoader(
      DataSource dataSource,
      NamedParameterJdbcTemplate jdbc,
      AdminInitializer admin,
      SignupService signup,
      TeamService teams,
      ProjectService projects,
      BenefitEditService benefits,
      ReviewService reviews,
      ProjectStartService starts,
      ChargeFacade charges,
      PledgeFacade pledges) {
    this.dataSource = dataSource;
    this.jdbc = jdbc;
    this.admin = admin;
    this.signup = signup;
    this.teams = teams;
    this.projects = projects;
    this.benefits = benefits;
    this.reviews = reviews;
    this.starts = starts;
    this.charges = charges;
    this.pledges = pledges;
  }

  @Override
  public void run(ApplicationArguments args) throws Exception {
    // Idempotent initializer: no dependence on ApplicationRunner bean iteration order.
    admin.run(args);
    // Hold a dedicated session lock; business services commit independently (no outer TX).
    try (Connection connection = dataSource.getConnection();
        var lock = connection.createStatement()) {
      lock.execute("SELECT pg_advisory_lock(20261208, 600)");
      try {
        if (jdbc.queryForObject("SELECT count(*) FROM member", Map.of(), Long.class) != 1
            || jdbc.queryForObject(
                    "SELECT count(*) FROM member WHERE role='ADMIN'", Map.of(), Long.class)
                != 1) {
          log.info("Demo seed skipped: database is not admin-only; existing data retained");
          return;
        }
        seed();
      } finally {
        lock.execute("SELECT pg_advisory_unlock(20261208, 600)");
      }
    }
  }

  private void seed() {
    LoginMember reviewer =
        jdbc.queryForObject(
            "SELECT member_id,email,name,password_hash FROM member WHERE role='ADMIN'",
            Map.of(),
            (r, n) ->
                new LoginMember(
                    r.getLong(1), r.getString(2), r.getString(3), "ADMIN", r.getString(4)));
    List<Long> members = new ArrayList<>();
    for (int i = 1; i <= 8; i++) {
      String email = "s" + i + (i == 7 ? "+rf" : i == 8 ? "+fail" : "") + "@dankook.ac.kr";
      long id =
          signup.signup(
              new SignupRequest(
                  email, "demo1234!", "demo1234!", "시연 회원 " + i, "컴퓨터공학", true, true));
      members.add(id);
      charges.charge(id, 300000, "demo-charge-" + id);
    }
    long first = teams.create(members.get(0), new TeamService.TeamForm("DEMO 팀 1", "P1~P5 시연"));
    teams.add(members.get(0), first, "s2@dankook.ac.kr");
    long second = teams.create(members.get(2), new TeamService.TeamForm("DEMO 팀 2", "심사 상태 시연"));
    teams.add(members.get(2), second, "s4@dankook.ac.kr");
    OffsetDateTime now =
        jdbc.queryForObject("SELECT clock_timestamp()", Map.of(), OffsetDateTime.class);
    Map<String, Long> ids = new LinkedHashMap<>();
    for (int i = 1; i <= 5; i++) {
      String name = "P" + i;
      long id =
          create(
              members.get(0),
              first,
              name,
              i == 2 ? "SINGLE" : "CUMULATIVE",
              i == 4 ? 1000000 : 150000,
              now,
              i == 3 ? now.plusMinutes(3) : i == 4 ? now.plusMinutes(4) : now.plusDays(7),
              i == 5 ? 1 : 10);
      reviews.request(members.get(0), id);
      reviews.decide(reviewer, id, "APPROVED", null);
      ids.put(name, id);
    }
    starts.startDueProjects();
    for (String name : List.of("P3", "P4")) {
      long id = ids.get(name);
      if (!"ONGOING"
          .equals(
              jdbc.queryForObject(
                  "SELECT status FROM project WHERE project_id=:id",
                  Map.of("id", id),
                  String.class)))
        throw new IllegalStateException("Demo project did not start: " + name);
      for (int index : name.equals("P3") ? List.of(4, 5, 7) : List.of(4, 5, 6))
        pledges.pledge(
            new PledgeTxService.PledgeCommand(
                members.get(index),
                id,
                60000,
                List.of(3000L, 10000L, 20000L),
                "demo-pledge-" + id + "-" + members.get(index)));
    }
    for (String state : List.of("DRAFT", "IN_REVIEW", "REVISION")) {
      long id =
          create(
              members.get(2),
              second,
              "DEMO " + state,
              "CUMULATIVE",
              150000,
              now,
              now.plusDays(7),
              10);
      if (!state.equals("DRAFT")) reviews.request(members.get(2), id);
      if (state.equals("REVISION")) reviews.decide(reviewer, id, "REVISION", "시연: 소개 보완 요청");
      ids.put(state, id);
    }
    log.info("Demo seed completed: projects={}", ids);
  }

  private long create(
      long owner,
      long team,
      String name,
      String policy,
      long goal,
      OffsetDateTime now,
      OffsetDateTime end,
      int capacity) {
    long id =
        projects.create(
            owner,
            team,
            new ProjectForm(
                name,
                "통합 시연 프로젝트",
                "DIGITAL",
                "https://example.test/demo.png",
                "https://example.test/video",
                null,
                "실제 서비스 기반 데이터",
                "베타",
                goal,
                now.minusDays(1),
                end,
                now.toLocalDate().plusMonths(2),
                policy));
    benefits.replace(
        owner,
        id,
        List.of(3000L, 10000L, 20000L).stream()
            .map(
                amount ->
                    new PledgeViews.BenefitInput(
                        amount, "혜택 " + amount, "시연 혜택", amount == 20000 ? capacity : null))
            .toList());
    return id;
  }
}
