package kr.ac.dankook.launch.support;

import java.time.*;
import java.util.*;
import kr.ac.dankook.launch.common.port.WalletService;
import kr.ac.dankook.launch.common.security.*;
import kr.ac.dankook.launch.member.*;
import kr.ac.dankook.launch.team.*;
import kr.ac.dankook.launch.wallet.ChargeFacade;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.transaction.support.TransactionTemplate;

@TestComponent
public class Fixtures {
  private final SignupService signup;
  private final TeamService teams;
  private final ChargeFacade charge;
  private final WalletService wallets;
  private final NamedParameterJdbcTemplate jdbc;
  private final TransactionTemplate tx;
  private final LoginMemberService logins;

  public Fixtures(
      SignupService signup,
      TeamService teams,
      ChargeFacade charge,
      WalletService wallets,
      NamedParameterJdbcTemplate jdbc,
      TransactionTemplate tx,
      LoginMemberService logins) {
    this.signup = signup;
    this.teams = teams;
    this.charge = charge;
    this.wallets = wallets;
    this.jdbc = jdbc;
    this.tx = tx;
    this.logins = logins;
  }

  public static String uniqueEmail() {
    return UUID.randomUUID() + "@test.local";
  }

  public long member() {
    return signup.signup(
        new SignupRequest(uniqueEmail(), "test1234!", "test1234!", "테스트 회원", "컴퓨터공학과", true, true));
  }

  public long memberWithBalance(long amount) {
    long id = member();
    while (amount > 0) {
      long chunk = Math.min(amount, 500000);
      charge.charge(id, chunk, UUID.randomUUID().toString());
      amount -= chunk;
    }
    return id;
  }

  public long admin() {
    long id = member();
    jdbc.update("UPDATE member SET role='ADMIN' WHERE member_id=:id", Map.of("id", id));
    return id;
  }

  public long team(long leaderId) {
    return teams.create(leaderId, new TeamService.TeamForm("테스트 팀", "소개"));
  }

  public LoginMember login(long id) {
    String email =
        jdbc.queryForObject(
            "SELECT email FROM member WHERE member_id=:id", Map.of("id", id), String.class);
    return (LoginMember) logins.loadUserByUsername(email);
  }

  public record BenefitSpec(long minAmount, String name, Integer capacity) {}

  public long ongoingProject(
      long teamId, long goal, String policy, OffsetDateTime endAt, List<BenefitSpec> benefits) {
    return tx.execute(
        status -> {
          long id =
              jdbc.queryForObject(
                  """
                  INSERT INTO project(team_id,name,tagline,category,image_url,video_url,problem_description,progress_stage,goal_amount,start_at,end_at,release_due_date,status,benefit_policy)
                  VALUES (:team,'테스트 프로젝트','소개','DIGITAL','https://example.test/image','https://example.test/video','설명','베타',:goal,clock_timestamp()-interval '1 day',:end,current_date+30,'ONGOING',:policy) RETURNING project_id
                  """,
                  new MapSqlParameterSource()
                      .addValue("team", teamId)
                      .addValue("goal", goal)
                      .addValue("end", endAt)
                      .addValue("policy", policy),
                  Long.class);
          for (var benefit : benefits)
            jdbc.update(
                "INSERT INTO benefit(project_id,min_amount,name,description,capacity,remaining)"
                    + " VALUES (:id,:min,:name,'혜택',:cap,:cap)",
                new MapSqlParameterSource()
                    .addValue("id", id)
                    .addValue("min", benefit.minAmount())
                    .addValue("name", benefit.name())
                    .addValue("cap", benefit.capacity()));
          wallets.createProjectWallet(id);
          return id;
        });
  }
}
