package kr.ac.dankook.launch.settle.reward;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.common.web.RequestKeys;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class RewardBulkService {
  public record Input(long minAmount, List<String> codes) {}

  public record Result(int assigned, int skipped, int leftoverCodes) {}

  private record Outcome(Result result, BusinessException failure) {}

  private final BoundRequestService requests;
  private final ObjectProvider<TeamAuthorization> teams;
  private final RewardDeliveryRepository deliveries;
  private final MockMailSender mail;
  private final NamedParameterJdbcTemplate jdbc;
  private final TransactionTemplate tx;
  private final ObjectMapper json;

  public RewardBulkService(
      BoundRequestService requests,
      ObjectProvider<TeamAuthorization> teams,
      RewardDeliveryRepository deliveries,
      MockMailSender mail,
      NamedParameterJdbcTemplate jdbc,
      @Qualifier("transactionTemplate") TransactionTemplate tx,
      ObjectMapper json) {
    this.requests = requests;
    this.teams = teams;
    this.deliveries = deliveries;
    this.mail = mail;
    this.jdbc = jdbc;
    this.tx = tx;
    this.json = json;
  }

  @Transactional(propagation = Propagation.NEVER)
  public Result assign(long member, long project, String key, Input input) {
    RequestKeys.require(key);
    if (project <= 0
        || input == null
        || input.minAmount() <= 0
        || input.codes() == null
        || input.codes().isEmpty()
        || input.codes().size() > 1000
        || input.codes().stream().anyMatch(c -> c == null || c.isBlank() || c.length() > 500))
      throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    // Freeze the caller's collection before fingerprinting and doing any work.
    Input frozen = new Input(input.minAmount(), List.copyOf(input.codes()));
    String hash = fingerprint(project, frozen);
    TeamAuthorization authorization = teams.getIfAvailable();
    if (authorization == null) throw new BusinessException(CommonErrorCode.BUSY);
    authorization.requireProjectMember(
        member, project); // no reservation for already unauthorized callers
    try {
      requests.reserve(key, member, hash); // durable binding survives business rollback/crash
      Outcome outcome =
          tx.execute(
              status -> {
                var state =
                    requests.lock(key, member, hash); // first lock, also serializes recovery/replay
                long team = authorization.requireProjectMember(member, project);
                deliveries.lockTeam(team);
                if (authorization.requireProjectMember(member, project) != team)
                  throw new BusinessException(CommonErrorCode.INVALID_STATE);
                var locked = deliveries.lockProject(project, team);
                if ("SUCCEEDED".equals(state.status()))
                  return new Outcome(result(state.resultId()), null);
                if ("FAILED".equals(state.status())) return new Outcome(null, state.failure());
                // Locks above survive this savepoint. No transactional service proxy is called in
                // perform().
                Object point = status.createSavepoint();
                try {
                  if (!Set.of("SUCCEEDED", "RELEASED").contains(locked.status()))
                    throw new BusinessException(SettleErrorCode.REWARD_NOT_ALLOWED);
                  Result result = perform(member, project, frozen, locked.name());
                  long id =
                      jdbc.queryForObject(
                          """
                          INSERT INTO reward_batch(request_key,member_id,project_id,min_amount,input_count,assigned,skipped,leftover_codes)
                          VALUES (:key,:member,:project,:min,:count,:assigned,:skipped,:left) RETURNING reward_batch_id
                          """,
                          Map.of(
                              "key",
                              key,
                              "member",
                              member,
                              "project",
                              project,
                              "min",
                              frozen.minAmount(),
                              "count",
                              frozen.codes().size(),
                              "assigned",
                              result.assigned(),
                              "skipped",
                              result.skipped(),
                              "left",
                              result.leftoverCodes()),
                          Long.class);
                  requests.succeed(key, id);
                  status.releaseSavepoint(point);
                  return new Outcome(result, null);
                } catch (BusinessException failure) {
                  status.rollbackToSavepoint(point);
                  status.releaseSavepoint(point);
                  requests.fail(
                      key, failure); // same key lock/TX, no rollback-to-failure-record gap
                  return new Outcome(null, failure);
                }
              });
      if (outcome.failure() != null) throw outcome.failure(); // only after terminal commit
      return outcome.result();
    } catch (DataAccessException failure) {
      // Infrastructure failures are nonterminal: keep PROCESSING binding and retry identical input.
      // Do not log driver exception details which may contain a reward code.
      throw new BusinessException(CommonErrorCode.BUSY);
    }
  }

  String fingerprint(long project, Input input) {
    try {
      byte[] canonical =
          json.writeValueAsString(
                  List.of(
                      "REWARD_BULK:v1",
                      Long.toString(project),
                      Long.toString(input.minAmount()),
                      input.codes()))
              .getBytes(StandardCharsets.UTF_8);
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical));
    } catch (JsonProcessingException | NoSuchAlgorithmException e) {
      throw new IllegalStateException("Cannot fingerprint request", e);
    }
  }

  private Result result(long id) {
    return jdbc.queryForObject(
        "SELECT assigned,skipped,leftover_codes FROM reward_batch WHERE reward_batch_id=:id",
        Map.of("id", id),
        (r, n) -> new Result(r.getInt(1), r.getInt(2), r.getInt(3)));
  }

  private Result perform(long member, long project, Input input, String projectName) {
    var p = Map.of("project", project, "min", input.minAmount());
    if (jdbc.queryForObject(
            "SELECT COUNT(*) FROM benefit WHERE project_id=:project AND min_amount=:min",
            p,
            Integer.class)
        != 1) throw new BusinessException(CommonErrorCode.NOT_FOUND);
    var ordered =
        jdbc.queryForList(
            """
            SELECT pl.pledge_id FROM pledge pl JOIN pledge_benefit pb ON pb.pledge_id=pl.pledge_id
            WHERE pl.project_id=:project AND pb.project_id=:project AND pb.min_amount=:min
              AND pl.status='PAID' AND pb.status='GRANTED' ORDER BY pl.pledged_at,pl.pledge_id
            """,
            p,
            Long.class);
    // Stable lock order independent of assignment order; serializes with individual/bulk-direct
    // writes.
    for (long id : ordered.stream().sorted().toList()) deliveries.lockPledge(project, id);
    Map<Long, RewardDeliveryRepository.Recipient> recipients = new HashMap<>();
    for (long id : ordered.stream().sorted().toList())
      recipients.put(id, deliveries.lockBenefit(project, id, input.minAmount()));
    Set<Long> existing =
        new HashSet<>(
            jdbc.queryForList(
                "SELECT pledge_id FROM delivery WHERE project_id=:project AND min_amount=:min",
                p,
                Long.class));
    int assigned = 0, skipped = 0;
    for (long id : ordered) {
      if (existing.contains(id)) {
        skipped++;
        continue;
      }
      if (assigned >= input.codes().size()) continue;
      var recipient = recipients.get(id);
      String code = input.codes().get(assigned);
      String subject = "[단국 Launch] " + projectName + " 리워드 안내";
      String body =
          "혜택: " + recipient.benefitName() + "\n코드/링크: " + code + "\n사이트의 내 후원에서도 확인할 수 있습니다";
      var sent = mail.send(recipient.email(), subject, body, 1);
      var target =
          new RewardDeliveryViews.Create(
              id, input.minAmount(), RewardDeliveryViews.Method.EMAIL, code, null);
      long delivery =
          deliveries
              .insert(
                  project,
                  member,
                  target,
                  sent == MockMailSender.Result.SUCCESS ? "SENT" : "FAILED")
              .orElseThrow(() -> new BusinessException(CommonErrorCode.INVALID_STATE));
      deliveries.log(delivery, 1, recipient.email(), subject, body, sent);
      assigned++;
    }
    return new Result(assigned, skipped, input.codes().size() - assigned);
  }
}
