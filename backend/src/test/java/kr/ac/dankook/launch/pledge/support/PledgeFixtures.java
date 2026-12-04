package kr.ac.dankook.launch.pledge.support;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import kr.ac.dankook.launch.common.code.PaymentType;
import kr.ac.dankook.launch.common.code.TransferType;
import kr.ac.dankook.launch.common.port.LedgerService;
import kr.ac.dankook.launch.common.port.PaymentService;
import kr.ac.dankook.launch.common.port.TransferCause;
import kr.ac.dankook.launch.common.port.WalletService;
import kr.ac.dankook.launch.common.security.LoginMember;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 공통 11.1 의 A Fixtures 와 같은 시그니처의 B 임시 픽스처. A 의 {@code support/Fixtures} 가 머지되면 그것으로 바꾼다. 테스트마다 새
 * 회원·팀·프로젝트를 만든다 (데이터를 지우지 않음).
 */
public class PledgeFixtures {
  public record BenefitSpec(long minAmount, String name, Integer capacity) {}

  private static final AtomicLong SEQ = new AtomicLong(System.nanoTime() % 1_000_000);

  private final NamedParameterJdbcTemplate jdbc;
  private final TransactionTemplate tx;
  private final WalletService wallets;
  private final PaymentService payments;
  private final LedgerService ledger;

  public PledgeFixtures(
      NamedParameterJdbcTemplate jdbc,
      TransactionTemplate tx,
      WalletService wallets,
      PaymentService payments,
      LedgerService ledger) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.wallets = wallets;
    this.payments = payments;
    this.ledger = ledger;
  }

  public static String uniqueEmail() {
    return "b" + SEQ.incrementAndGet() + "@test.local";
  }

  public long member() {
    return tx.execute(
        s -> {
          Long id =
              jdbc.queryForObject(
                  """
                  INSERT INTO member (email, password_hash, name, privacy_consent_at)
                  VALUES (:e, 'x', '테스트', clock_timestamp()) RETURNING member_id
                  """,
                  Map.of("e", uniqueEmail()),
                  Long.class);
          wallets.createMemberWallet(id);
          return id;
        });
  }

  public long memberWithBalance(long amount) {
    long id = member();
    tx.executeWithoutResult(
        s -> {
          long paymentId = payments.create(id, PaymentType.CHARGE, amount, null, null);
          ledger.move(
              TransferType.CHARGE,
              null,
              wallets.memberWalletId(id),
              amount,
              TransferCause.payment(paymentId));
        });
    return id;
  }

  public long team(long leaderId) {
    return tx.execute(
        s -> {
          Long t =
              jdbc.queryForObject(
                  "INSERT INTO team (name) VALUES ('테스트팀') RETURNING team_id", Map.of(), Long.class);
          jdbc.update(
              "INSERT INTO team_member (team_id, member_id, role, status) VALUES (:t, :m, 'LEADER', 'ACTIVE')",
              Map.of("t", t, "m", leaderId));
          return t;
        });
  }

  public long ongoingProject(
      long teamId, long goal, String policy, OffsetDateTime endAt, List<BenefitSpec> benefits) {
    return tx.execute(
        s -> {
          long p = insertProject(teamId, goal, policy, "ONGOING", endAt);
          insertBenefits(p, benefits);
          wallets.createProjectWallet(p);
          return p;
        });
  }

  /** B-01 테스트용 작성 중 프로젝트 (보관 지갑 없음). */
  public long draftProject(long teamId, String policy, List<BenefitSpec> benefits) {
    return tx.execute(
        s -> {
          long p = insertProject(teamId, 100_000, policy, "DRAFT", null);
          insertBenefits(p, benefits);
          return p;
        });
  }

  public LoginMember login(long memberId) {
    return jdbc.queryForObject(
        "SELECT member_id, email, name, role, password_hash FROM member WHERE member_id = :m",
        Map.of("m", memberId),
        (rs, i) ->
            new LoginMember(
                rs.getLong("member_id"),
                rs.getString("email"),
                rs.getString("name"),
                rs.getString("role"),
                rs.getString("password_hash")));
  }

  public long balance(long memberId) {
    return wallets.balanceOf(wallets.memberWalletId(memberId));
  }

  public long projectBalance(long projectId) {
    return wallets.balanceOf(wallets.projectWalletId(projectId));
  }

  private long insertProject(long teamId, long goal, String policy, String status, OffsetDateTime endAt) {
    return jdbc.queryForObject(
        """
        INSERT INTO project (team_id, name, tagline, category, image_url, video_url, problem_description,
                             progress_stage, goal_amount, start_at, end_at, release_due_date, status, benefit_policy)
        VALUES (:t, '테스트 프로젝트', '한 줄 소개', 'DIGITAL', 'https://img.test/a.png', 'https://video.test/a',
                '문제 설명', '베타', :goal,
                clock_timestamp() - INTERVAL '1 day',
                COALESCE(CAST(:endAt AS TIMESTAMPTZ), clock_timestamp() + INTERVAL '30 days'),
                CURRENT_DATE + 60, :status, :policy)
        RETURNING project_id
        """,
        new MapSqlParameterSource()
            .addValue("t", teamId)
            .addValue("goal", goal)
            .addValue("endAt", endAt)
            .addValue("status", status)
            .addValue("policy", policy),
        Long.class);
  }

  private void insertBenefits(long projectId, List<BenefitSpec> benefits) {
    for (BenefitSpec b : benefits)
      jdbc.update(
          """
          INSERT INTO benefit (project_id, min_amount, name, description, capacity, remaining)
          VALUES (:p, :m, :n, '혜택 설명', :c, :c)
          """,
          new MapSqlParameterSource()
              .addValue("p", projectId)
              .addValue("m", b.minAmount())
              .addValue("n", b.name())
              .addValue("c", b.capacity()));
  }
}
