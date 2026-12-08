package kr.ac.dankook.launch.project;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.common.security.LoginMember;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewService {
  private final org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc;
  private final ProjectRepository repo;
  private final ProjectService projects;
  private final TeamAuthorization auth;
  private final PaymentService payments;
  private final LedgerService ledger;
  private final WalletService wallets;
  private final RefundService refunds;
  private final ObjectMapper om;

  public ReviewService(
      org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc,
      ProjectRepository repo,
      ProjectService projects,
      TeamAuthorization auth,
      PaymentService payments,
      LedgerService ledger,
      WalletService wallets,
      RefundService refunds,
      ObjectMapper om) {
    this.jdbc = jdbc;
    this.repo = repo;
    this.projects = projects;
    this.auth = auth;
    this.payments = payments;
    this.ledger = ledger;
    this.wallets = wallets;
    this.refunds = refunds;
    this.om = om;
  }

  public record Requested(int round, boolean regFeeCharged) {}

  @Transactional
  public Requested request(long me, long id) {
    var p = projects.lockForMember(me, id, true);
    if (!p.status().equals("DRAFT")) throw new BusinessException(CommonErrorCode.INVALID_STATE);
    List<String> missing = new ArrayList<>();
    if (repo.benefitCount(id) == 0) missing.add("혜택 그룹을 1개 이상 등록하세요");
    try {
      projects.validate(p.form());
    } catch (InputValidationException e) {
      missing.addAll(e.fields().values());
    }
    if (!missing.isEmpty())
      throw new BusinessException(ProjectErrorCode.REVIEW_INCOMPLETE, Map.of("missing", missing));
    int round =
        jdbc.queryForObject(
            "INSERT INTO review(project_id,review_round,requested_by,requested_at) SELECT"
                + " :id,COALESCE(MAX(review_round),0)+1,:me,clock_timestamp() FROM review WHERE"
                + " project_id=:id RETURNING review_round",
            Map.of("id", id, "me", me),
            Integer.class);
    boolean first = repo.registration(id).isEmpty();
    if (first) {
      long payment = payments.create(me, PaymentType.REG_FEE, ProjectService.REG_FEE, id, null);
      ledger.move(
          TransferType.REG_FEE,
          wallets.memberWalletId(me),
          wallets.platformWalletId(),
          ProjectService.REG_FEE,
          TransferCause.payment(payment));
    }
    repo.status(id, "IN_REVIEW");
    return new Requested(round, first);
  }

  public record History(
      int round,
      String requestedByName,
      OffsetDateTime requestedAt,
      String reviewerName,
      String decision,
      String reason,
      OffsetDateTime decidedAt) {}

  List<History> history(long id) {
    return jdbc.query(
        """
        SELECT review_round,m.name,requested_at,admin.name AS reviewer_name,decision,reason,decided_at FROM review r JOIN member m ON m.member_id=r.requested_by LEFT JOIN member admin ON admin.member_id=r.reviewer_id WHERE project_id=:id ORDER BY review_round
        """,
        Map.of("id", id),
        (rs, n) ->
            new History(
                rs.getInt(1),
                rs.getString(2),
                rs.getObject(3, OffsetDateTime.class),
                rs.getString(4),
                rs.getString(5),
                rs.getString(6),
                rs.getObject(7, OffsetDateTime.class)));
  }

  public List<History> histories(long me, long id) {
    auth.requireProjectMember(me, id);
    return history(id);
  }

  static void admin(LoginMember me) {
    if (me == null || !me.isAdmin()) throw new BusinessException(CommonErrorCode.FORBIDDEN);
  }

  public record Pending(
      long projectId,
      int round,
      String projectName,
      String teamName,
      String requesterName,
      OffsetDateTime requestedAt) {}

  public List<Pending> pending(LoginMember me) {
    admin(me);
    return jdbc.query(
        """
        SELECT r.project_id,r.review_round,p.name,t.name,m.name,r.requested_at FROM review r JOIN project p USING(project_id) JOIN team t USING(team_id) JOIN member m ON m.member_id=r.requested_by WHERE r.decision IS NULL ORDER BY r.requested_at,r.project_id
        """,
        Map.of(),
        (rs, n) ->
            new Pending(
                rs.getLong(1),
                rs.getInt(2),
                rs.getString(3),
                rs.getString(4),
                rs.getString(5),
                rs.getObject(6, OffsetDateTime.class)));
  }

  public record Benefit(long minAmount, String name, String description, Integer capacity) {}

  public record Payer(long memberId, String name) {}

  public record Detail(
      Map<String, Object> project,
      List<Benefit> benefits,
      List<History> reviews,
      Payer regFeePayer) {}

  @Transactional(readOnly = true)
  public Detail detail(LoginMember me, long id) {
    admin(me);
    var p = repo.get(id, false);
    Map<String, Object> form =
        om.convertValue(
            p.form(), new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
    form.put("status", p.status());
    form.put("teamName", p.teamName());
    var benefits =
        jdbc.query(
            "SELECT min_amount,name,description,capacity FROM benefit WHERE project_id=:id ORDER BY"
                + " min_amount",
            Map.of("id", id),
            (rs, n) ->
                new Benefit(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getObject(4, Integer.class)));
    var payer =
        jdbc
            .query(
                "SELECT m.member_id,m.name FROM payment p JOIN member m USING(member_id) WHERE"
                    + " p.project_id=:id AND p.type='REG_FEE'",
                Map.of("id", id),
                (rs, n) -> new Payer(rs.getLong(1), rs.getString(2)))
            .stream()
            .findFirst()
            .orElse(null);
    return new Detail(form, benefits, history(id), payer);
  }

  public record Decision(String status, boolean regFeeRefunded) {}

  @Transactional
  public Decision decide(LoginMember me, long id, String decision, String reason) {
    admin(me);
    if (decision == null || !Set.of("APPROVED", "REVISION", "REJECTED").contains(decision))
      throw new InputValidationException(
          CommonErrorCode.INVALID_INPUT, Map.of("decision", "심사 결정을 선택해 주세요."));
    if ((!decision.equals("APPROVED") && (reason == null || reason.isBlank()))
        || (reason != null && reason.length() > 500))
      throw new InputValidationException(
          CommonErrorCode.INVALID_INPUT, Map.of("reason", "보완·반려 사유는 1~500자로 입력해 주세요."));
    var p = repo.get(id, true);
    if (!p.status().equals("IN_REVIEW")) throw new BusinessException(CommonErrorCode.INVALID_STATE);
    var rounds =
        jdbc.queryForList(
            "SELECT review_round FROM review WHERE project_id=:id AND decision IS NULL FOR UPDATE",
            Map.of("id", id),
            Integer.class);
    if (rounds.size() != 1) throw new BusinessException(CommonErrorCode.INVALID_STATE);
    jdbc.update(
        "UPDATE review SET"
            + " reviewer_id=:me,decision=:decision,reason=:reason,decided_at=clock_timestamp()"
            + " WHERE project_id=:id AND review_round=:round",
        new MapSqlParameterSource()
            .addValue("me", me.memberId())
            .addValue("decision", decision)
            .addValue("reason", reason)
            .addValue("id", id)
            .addValue("round", rounds.getFirst()));
    String status =
        switch (decision) {
          case "APPROVED" -> "APPROVED";
          case "REVISION" -> "DRAFT";
          default -> "REJECTED";
        };
    repo.status(id, status);
    boolean rejected = decision.equals("REJECTED");
    if (rejected)
      refunds.refundImmediately(
          repo.registration(id)
              .orElseThrow(() -> new BusinessException(CommonErrorCode.INVALID_STATE)),
          RefundReason.REVIEW_REJECTED);
    return new Decision(status, rejected);
  }
}
