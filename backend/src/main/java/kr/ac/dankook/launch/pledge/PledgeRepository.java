package kr.ac.dankook.launch.pledge;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import kr.ac.dankook.launch.pledge.PledgeViews.BenefitInput;
import kr.ac.dankook.launch.pledge.PledgeViews.GrantedBenefit;
import kr.ac.dankook.launch.pledge.PledgeViews.MyPledge;
import kr.ac.dankook.launch.pledge.PledgeViews.MyPledgeBenefit;
import kr.ac.dankook.launch.pledge.PledgeViews.ProjectCard;
import kr.ac.dankook.launch.pledge.PledgeViews.RefundView;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

/** B 소유 테이블(benefit, pledge, pledge_benefit) 쓰기와 B 화면용 읽기 전용 조회. SQL은 B.3 순서·형태 그대로. */
@Repository
public class PledgeRepository {
  private final NamedParameterJdbcTemplate jdbc;

  public PledgeRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  // =====================================================================
  // project (A 소유) — 읽기 + 잠금만
  // =====================================================================

  /** 후원·취소 1번: 프로젝트 공유 잠금 + 모집 상태 재확인 (공통 7.4). */
  public record OpenCheck(String status, BenefitPolicy policy, boolean open) {}

  public Optional<OpenCheck> lockProjectForShare(long projectId) {
    return jdbc
        .query(
            """
            SELECT status, benefit_policy, (status = 'ONGOING' AND clock_timestamp() < end_at) AS open
              FROM project WHERE project_id = :p FOR SHARE
            """,
            Map.of("p", projectId),
            (rs, i) ->
                new OpenCheck(
                    rs.getString("status"),
                    BenefitPolicy.valueOf(rs.getString("benefit_policy")),
                    rs.getBoolean("open")))
        .stream()
        .findFirst();
  }

  /** 혜택 편집: DRAFT 확인용 배타 잠금 (B.3.1). */
  public Optional<String> lockProjectStatus(long projectId) {
    return jdbc
        .queryForList(
            "SELECT status FROM project WHERE project_id = :p FOR UPDATE",
            Map.of("p", projectId),
            String.class)
        .stream()
        .findFirst();
  }

  public record ProjectHeader(String status, BenefitPolicy policy) {}

  public Optional<ProjectHeader> findProjectHeader(long projectId) {
    return jdbc
        .query(
            "SELECT status, benefit_policy FROM project WHERE project_id = :p",
            Map.of("p", projectId),
            (rs, i) ->
                new ProjectHeader(
                    rs.getString("status"), BenefitPolicy.valueOf(rs.getString("benefit_policy"))))
        .stream()
        .findFirst();
  }

  /** B-09 진행 중 프로젝트 목록 (B.3.2). */
  public List<ProjectCard> findOngoing(String category, int size, int offset) {
    var params =
        new MapSqlParameterSource()
            .addValue("category", category)
            .addValue("size", size)
            .addValue("offset", offset);
    return jdbc.query(
        """
        SELECT p.project_id, p.name, p.tagline, p.category, p.image_url, p.progress_stage, p.goal_amount, p.end_at,
               t.name AS team_name,
               COALESCE((SELECT SUM(pl.amount) FROM pledge pl
                          WHERE pl.project_id = p.project_id AND pl.status = 'PAID'), 0) AS raised_amount
          FROM project p
          JOIN team t ON t.team_id = p.team_id
         WHERE p.status = 'ONGOING'
           AND p.end_at > clock_timestamp()
           AND (CAST(:category AS VARCHAR) IS NULL OR p.category = CAST(:category AS VARCHAR))
         ORDER BY p.end_at, p.project_id
         LIMIT :size OFFSET :offset
        """,
        params,
        (rs, i) -> {
          long goal = rs.getLong("goal_amount");
          long raised = rs.getLong("raised_amount");
          return new ProjectCard(
              rs.getLong("project_id"),
              rs.getString("name"),
              rs.getString("tagline"),
              rs.getString("category"),
              rs.getString("image_url"),
              rs.getString("progress_stage"),
              rs.getString("team_name"),
              goal,
              raised,
              percent(raised, goal),
              rs.getObject("end_at", OffsetDateTime.class));
        });
  }

  public long countOngoing(String category) {
    Long n =
        jdbc.queryForObject(
            """
            SELECT COUNT(*) FROM project p
             WHERE p.status = 'ONGOING'
               AND p.end_at > clock_timestamp()
               AND (CAST(:category AS VARCHAR) IS NULL OR p.category = CAST(:category AS VARCHAR))
            """,
            new MapSqlParameterSource("category", category),
            Long.class);
    return n == null ? 0 : n;
  }

  /** B-02 상세용 프로젝트 행. 모인 금액·후원자 수는 v_project_progress (V201). */
  public record ProjectDetailRow(
      long projectId,
      long teamId,
      String name,
      String tagline,
      String category,
      String imageUrl,
      String videoUrl,
      String demoUrl,
      String problemDescription,
      String progressStage,
      String teamName,
      String status,
      long goalAmount,
      Long confirmedAmount,
      long paidAmount,
      long supporterCount,
      OffsetDateTime startAt,
      OffsetDateTime endAt,
      LocalDate releaseDueDate,
      OffsetDateTime releasedAt,
      String releaseUrl,
      BenefitPolicy policy,
      boolean open) {}

  public Optional<ProjectDetailRow> findProjectDetail(long projectId) {
    return jdbc
        .query(
            """
            SELECT p.project_id, p.team_id, p.name, p.tagline, p.category, p.image_url, p.video_url, p.demo_url,
                   p.problem_description, p.progress_stage, t.name AS team_name, p.status, p.goal_amount,
                   p.confirmed_amount, v.raised_amount, v.supporter_count, p.start_at, p.end_at,
                   p.release_due_date, p.released_at, p.release_url, p.benefit_policy,
                   (p.status = 'ONGOING' AND clock_timestamp() < p.end_at) AS open
              FROM project p
              JOIN team t ON t.team_id = p.team_id
              JOIN v_project_progress v ON v.project_id = p.project_id
             WHERE p.project_id = :p
            """,
            Map.of("p", projectId),
            (rs, i) ->
                new ProjectDetailRow(
                    rs.getLong("project_id"),
                    rs.getLong("team_id"),
                    rs.getString("name"),
                    rs.getString("tagline"),
                    rs.getString("category"),
                    rs.getString("image_url"),
                    rs.getString("video_url"),
                    rs.getString("demo_url"),
                    rs.getString("problem_description"),
                    rs.getString("progress_stage"),
                    rs.getString("team_name"),
                    rs.getString("status"),
                    rs.getLong("goal_amount"),
                    rs.getObject("confirmed_amount", Long.class),
                    rs.getLong("raised_amount"),
                    rs.getLong("supporter_count"),
                    rs.getObject("start_at", OffsetDateTime.class),
                    rs.getObject("end_at", OffsetDateTime.class),
                    rs.getObject("release_due_date", LocalDate.class),
                    rs.getObject("released_at", OffsetDateTime.class),
                    rs.getString("release_url"),
                    BenefitPolicy.valueOf(rs.getString("benefit_policy")),
                    rs.getBoolean("open")))
        .stream()
        .findFirst();
  }

  public Optional<Long> findTeamIdOfProject(long projectId) {
    return jdbc
        .queryForList(
            "SELECT team_id FROM project WHERE project_id = :p", Map.of("p", projectId), Long.class)
        .stream()
        .findFirst();
  }

  // =====================================================================
  // benefit
  // =====================================================================

  private static final RowMapper<BenefitRow> BENEFIT_ROW =
      (rs, i) ->
          new BenefitRow(
              rs.getLong("min_amount"),
              rs.getString("name"),
              rs.getString("description"),
              rs.getObject("capacity", Integer.class),
              rs.getObject("remaining", Integer.class));

  public List<BenefitRow> findBenefits(long projectId) {
    return jdbc.query(
        """
        SELECT min_amount, name, description, capacity, remaining
          FROM benefit WHERE project_id = :p ORDER BY min_amount
        """,
        Map.of("p", projectId),
        BENEFIT_ROW);
  }

  /** 후원 3번: 자격 혜택 그룹을 min_amount 오름차순으로 배타 잠금 (SIR-11). */
  public List<BenefitRow> lockEligibleBenefits(long projectId, long amount) {
    return jdbc.query(
        """
        SELECT min_amount, name, description, capacity, remaining
          FROM benefit
         WHERE project_id = :p AND min_amount <= :amount
         ORDER BY min_amount
           FOR UPDATE
        """,
        Map.of("p", projectId, "amount", amount),
        BENEFIT_ROW);
  }

  /** 후원 5번: 선착순 자리 확보 (BR-08 조건부 UPDATE). false = 자리 없음. */
  public boolean takeSeat(long projectId, long minAmount) {
    return jdbc.update(
            """
            UPDATE benefit SET remaining = remaining - 1
             WHERE project_id = :p AND min_amount = :m AND remaining > 0
            """,
            Map.of("p", projectId, "m", minAmount))
        == 1;
  }

  /** B.3.1: DRAFT 에서는 지우고 다시 넣는다. */
  public void replaceBenefits(long projectId, List<BenefitInput> inputs) {
    jdbc.update("DELETE FROM benefit WHERE project_id = :p", Map.of("p", projectId));
    if (inputs.isEmpty()) return;
    SqlParameterSource[] batch =
        inputs.stream()
            .map(
                b ->
                    new MapSqlParameterSource()
                        .addValue("p", projectId)
                        .addValue("minAmount", b.minAmount())
                        .addValue("name", b.name().trim())
                        .addValue("description", b.description().trim())
                        .addValue("capacity", b.capacity()))
            .toArray(SqlParameterSource[]::new);
    jdbc.batchUpdate(
        """
        INSERT INTO benefit (project_id, min_amount, name, description, capacity, remaining)
        VALUES (:p, :minAmount, :name, :description, :capacity, :capacity)
        """,
        batch);
  }

  // =====================================================================
  // pledge / pledge_benefit
  // =====================================================================

  public long insertPledge(long memberId, long projectId, long amount) {
    Long id =
        jdbc.queryForObject(
            """
            INSERT INTO pledge (member_id, project_id, amount, status)
            VALUES (:me, :p, :amount, 'PAID') RETURNING pledge_id
            """,
            Map.of("me", memberId, "p", projectId, "amount", amount),
            Long.class);
    if (id == null) throw new IllegalStateException("pledge_id 를 받지 못했습니다.");
    return id;
  }

  public void insertPledgeBenefits(long pledgeId, long projectId, List<Long> minAmounts) {
    if (minAmounts.isEmpty()) return;
    SqlParameterSource[] batch =
        minAmounts.stream()
            .map(
                m ->
                    new MapSqlParameterSource()
                        .addValue("pledgeId", pledgeId)
                        .addValue("p", projectId)
                        .addValue("m", m))
            .toArray(SqlParameterSource[]::new);
    jdbc.batchUpdate(
        """
        INSERT INTO pledge_benefit (pledge_id, project_id, min_amount, status)
        VALUES (:pledgeId, :p, :m, 'GRANTED')
        """,
        batch);
  }

  /** 취소 1번: 본인 후원의 프로젝트. */
  public Optional<Long> findProjectOfMyPledge(long pledgeId, long memberId) {
    return jdbc
        .queryForList(
            "SELECT project_id FROM pledge WHERE pledge_id = :pledgeId AND member_id = :me",
            Map.of("pledgeId", pledgeId, "me", memberId),
            Long.class)
        .stream()
        .findFirst();
  }

  public record LockedPledge(String status, long amount) {}

  /** 취소 3번. */
  public LockedPledge lockPledge(long pledgeId) {
    return jdbc.queryForObject(
        "SELECT status, amount FROM pledge WHERE pledge_id = :pledgeId FOR UPDATE",
        Map.of("pledgeId", pledgeId),
        (rs, i) -> new LockedPledge(rs.getString("status"), rs.getLong("amount")));
  }

  public record GrantedSeat(long minAmount, Integer capacity) {}

  /** 취소 4번: 부여된 혜택 그룹을 min_amount 오름차순으로 잠금. */
  public List<GrantedSeat> lockGrantedBenefits(long pledgeId) {
    return jdbc.query(
        """
        SELECT pb.min_amount, b.capacity
          FROM pledge_benefit pb JOIN benefit b ON b.project_id = pb.project_id AND b.min_amount = pb.min_amount
         WHERE pb.pledge_id = :pledgeId AND pb.status = 'GRANTED'
         ORDER BY pb.min_amount
           FOR UPDATE OF b
        """,
        Map.of("pledgeId", pledgeId),
        (rs, i) -> new GrantedSeat(rs.getLong("min_amount"), rs.getObject("capacity", Integer.class)));
  }

  public void releaseSeat(long projectId, long minAmount) {
    jdbc.update(
        """
        UPDATE benefit SET remaining = remaining + 1
         WHERE project_id = :p AND min_amount = :m AND capacity IS NOT NULL
        """,
        Map.of("p", projectId, "m", minAmount));
  }

  public void cancelPledgeBenefits(long pledgeId) {
    jdbc.update(
        "UPDATE pledge_benefit SET status = 'CANCELED' WHERE pledge_id = :pledgeId AND status = 'GRANTED'",
        Map.of("pledgeId", pledgeId));
  }

  /** 취소 5번: 후원의 결제 (C 소유, 읽기). */
  public long findPaymentIdOfPledge(long pledgeId) {
    Long id =
        jdbc.queryForObject(
            "SELECT payment_id FROM payment WHERE pledge_id = :pledgeId",
            Map.of("pledgeId", pledgeId),
            Long.class);
    if (id == null) throw new IllegalStateException("후원 결제가 없습니다: " + pledgeId);
    return id;
  }

  /** 취소 6번. */
  public void markPledgeCanceled(long pledgeId) {
    jdbc.update(
        """
        UPDATE pledge SET status = 'CANCELED', canceled_at = clock_timestamp()
         WHERE pledge_id = :pledgeId
        """,
        Map.of("pledgeId", pledgeId));
  }

  /** 취소 replay: 저장된 refund_id 로 결과 복원. */
  public Optional<long[]> findCancelResultByRefund(long refundId) {
    return jdbc
        .query(
            """
            SELECT pay.pledge_id, r.amount
              FROM refund r JOIN payment pay ON pay.payment_id = r.payment_id
             WHERE r.refund_id = :refundId
            """,
            Map.of("refundId", refundId),
            (rs, i) -> new long[] {rs.getLong("pledge_id"), rs.getLong("amount")})
        .stream()
        .findFirst();
  }

  // =====================================================================
  // 결과·내 후원 조회
  // =====================================================================

  public record PledgeHead(
      long pledgeId, long projectId, String projectName, long amount, OffsetDateTime pledgedAt) {}

  public Optional<PledgeHead> findMyPledgeHead(long pledgeId, long memberId) {
    return jdbc
        .query(
            """
            SELECT pl.pledge_id, pl.project_id, p.name AS project_name, pl.amount, pl.pledged_at
              FROM pledge pl JOIN project p ON p.project_id = pl.project_id
             WHERE pl.pledge_id = :pledgeId AND pl.member_id = :me
            """,
            Map.of("pledgeId", pledgeId, "me", memberId),
            (rs, i) ->
                new PledgeHead(
                    rs.getLong("pledge_id"),
                    rs.getLong("project_id"),
                    rs.getString("project_name"),
                    rs.getLong("amount"),
                    rs.getObject("pledged_at", OffsetDateTime.class)))
        .stream()
        .findFirst();
  }

  public List<GrantedBenefit> findGrantedBenefits(long pledgeId) {
    return jdbc.query(
        """
        SELECT b.min_amount, b.name
          FROM pledge_benefit pb
          JOIN benefit b ON b.project_id = pb.project_id AND b.min_amount = pb.min_amount
         WHERE pb.pledge_id = :pledgeId
         ORDER BY b.min_amount
        """,
        Map.of("pledgeId", pledgeId),
        (rs, i) -> new GrantedBenefit(rs.getLong("min_amount"), rs.getString("name")));
  }

  /** B-08, D-10 내 후원 (B.3.6). */
  public List<MyPledge> findMyPledges(long memberId) {
    record Head(
        long pledgeId,
        long amount,
        String pledgeStatus,
        OffsetDateTime pledgedAt,
        OffsetDateTime canceledAt,
        long projectId,
        String projectName,
        String imageUrl,
        String projectStatus,
        boolean cancelable,
        RefundView refund) {}

    List<Head> heads =
        jdbc.query(
            """
            SELECT pl.pledge_id, pl.amount, pl.status AS pledge_status, pl.pledged_at, pl.canceled_at,
                   p.project_id, p.name AS project_name, p.image_url, p.status AS project_status, p.end_at,
                   (pl.status = 'PAID' AND p.status = 'ONGOING' AND p.end_at > clock_timestamp()) AS cancelable,
                   r.status AS refund_status, r.reason AS refund_reason, r.completed_at AS refunded_at
              FROM pledge pl
              JOIN project p   ON p.project_id = pl.project_id
              JOIN payment pay ON pay.pledge_id = pl.pledge_id
              LEFT JOIN refund r ON r.payment_id = pay.payment_id
             WHERE pl.member_id = :me
             ORDER BY pl.pledged_at DESC, pl.pledge_id DESC
            """,
            Map.of("me", memberId),
            (rs, i) -> {
              String refundStatus = rs.getString("refund_status");
              RefundView refund =
                  refundStatus == null
                      ? null
                      : new RefundView(
                          refundStatus,
                          rs.getString("refund_reason"),
                          rs.getObject("refunded_at", OffsetDateTime.class));
              return new Head(
                  rs.getLong("pledge_id"),
                  rs.getLong("amount"),
                  rs.getString("pledge_status"),
                  rs.getObject("pledged_at", OffsetDateTime.class),
                  rs.getObject("canceled_at", OffsetDateTime.class),
                  rs.getLong("project_id"),
                  rs.getString("project_name"),
                  rs.getString("image_url"),
                  rs.getString("project_status"),
                  rs.getBoolean("cancelable"),
                  refund);
            });
    if (heads.isEmpty()) return List.of();

    Map<Long, List<MyPledgeBenefit>> byPledge = new HashMap<>();
    jdbc.query(
        """
        SELECT pb.pledge_id, b.min_amount, b.name, pb.status AS grant_status, d.method, d.status AS delivery_status, d.code_url
          FROM pledge_benefit pb
          JOIN benefit b ON b.project_id = pb.project_id AND b.min_amount = pb.min_amount
          LEFT JOIN delivery d ON d.pledge_id = pb.pledge_id AND d.project_id = pb.project_id AND d.min_amount = pb.min_amount
         WHERE pb.pledge_id IN (:pledgeIds)
         ORDER BY pb.pledge_id, b.min_amount
        """,
        Map.of("pledgeIds", heads.stream().map(Head::pledgeId).toList()),
        rs -> {
          byPledge
              .computeIfAbsent(rs.getLong("pledge_id"), k -> new ArrayList<>())
              .add(
                  new MyPledgeBenefit(
                      rs.getLong("min_amount"),
                      rs.getString("name"),
                      rs.getString("grant_status"),
                      rs.getString("delivery_status"),
                      rs.getString("method"),
                      rs.getString("code_url")));
        });

    Map<Long, MyPledge> ordered = new LinkedHashMap<>();
    for (Head h : heads) {
      ordered.put(
          h.pledgeId(),
          new MyPledge(
              h.pledgeId(),
              h.projectId(),
              h.projectName(),
              h.imageUrl(),
              h.projectStatus(),
              h.amount(),
              h.pledgeStatus(),
              h.pledgedAt(),
              h.canceledAt(),
              h.cancelable(),
              h.refund(),
              byPledge.getOrDefault(h.pledgeId(), List.of())));
    }
    return List.copyOf(ordered.values());
  }

  static int percent(long raised, long goal) {
    if (goal <= 0) return 0;
    return (int) Math.min(Integer.MAX_VALUE, raised * 100 / goal);
  }
}
