package kr.ac.dankook.launch.pledge.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import kr.ac.dankook.launch.common.code.PaymentType;
import kr.ac.dankook.launch.common.code.RequestAction;
import kr.ac.dankook.launch.common.code.TransferType;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.common.error.ErrorCode;
import kr.ac.dankook.launch.common.port.IdempotencyService;
import kr.ac.dankook.launch.common.port.LedgerService;
import kr.ac.dankook.launch.common.port.PaymentService;
import kr.ac.dankook.launch.common.port.RefundService;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.common.port.TransferCause;
import kr.ac.dankook.launch.common.port.TransferCommand;
import kr.ac.dankook.launch.settle.refund.RefundServiceImpl;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * B 통합 테스트 전용 임시 포트 (운영 코드 아님).
 *
 * <p>A 의 TeamAuthorization, C 의 Payment·Ledger·Idempotency 진짜 구현이 머지되기 전까지 B 의 TS 시나리오를 실제 PostgreSQL 16
 * 에서 돌리기 위해 공통 6.3 계약을 문서 SQL 그대로 최소 구현한다. RefundService 는 D 의 진짜 구현을 쓴다.
 *
 * <p><b>A·C 구현이 머지되면 이 파일과 {@code @Import(PledgeTestPorts.class)} 를 지우고 진짜 빈으로 테스트한다.</b>
 */
@TestConfiguration
public class PledgeTestPorts {

  /** C 의 WalletErrorCode.INSUFFICIENT_BALANCE 와 같은 이름·상태 (공통 6.2 표). */
  enum TestWalletError implements ErrorCode {
    INSUFFICIENT_BALANCE;

    public HttpStatus status() {
      return HttpStatus.CONFLICT;
    }

    public String message() {
      return "잔액이 부족합니다. 충전 후 다시 시도해 주세요.";
    }
  }

  /** 임시 RefundService 와 D 의 RefundServiceImpl 이 함께 있으므로 D 구현을 우선한다. */
  @Bean
  @Primary
  RefundService primaryRefundService(RefundServiceImpl impl) {
    return impl;
  }

  @Bean
  @Primary
  TeamAuthorization testTeamAuthorization(NamedParameterJdbcTemplate jdbc) {
    return new TestTeamAuthorization(jdbc);
  }

  @Bean
  @Primary
  PaymentService testPaymentService(NamedParameterJdbcTemplate jdbc) {
    return new TestPaymentService(jdbc);
  }

  @Bean
  @Primary
  LedgerService testLedgerService(NamedParameterJdbcTemplate jdbc) {
    return new TestLedgerService(jdbc);
  }

  @Bean
  @Primary
  IdempotencyService testIdempotencyService(NamedParameterJdbcTemplate jdbc) {
    return new TestIdempotencyService(jdbc);
  }

  // ---------------------------------------------------------------- A.3.3
  static class TestTeamAuthorization implements TeamAuthorization {
    private final NamedParameterJdbcTemplate jdbc;

    TestTeamAuthorization(NamedParameterJdbcTemplate jdbc) {
      this.jdbc = jdbc;
    }

    private Optional<String> role(long memberId, long teamId) {
      return jdbc
          .queryForList(
              "SELECT role FROM team_member WHERE team_id = :t AND member_id = :m AND status = 'ACTIVE'",
              Map.of("t", teamId, "m", memberId),
              String.class)
          .stream()
          .findFirst();
    }

    private long teamOf(long projectId) {
      return jdbc
          .queryForList(
              "SELECT team_id FROM project WHERE project_id = :p", Map.of("p", projectId), Long.class)
          .stream()
          .findFirst()
          .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    }

    public void requireActiveMember(long memberId, long teamId) {
      if (role(memberId, teamId).isEmpty()) throw new BusinessException(CommonErrorCode.FORBIDDEN);
    }

    public void requireLeader(long memberId, long teamId) {
      if (!role(memberId, teamId).filter("LEADER"::equals).isPresent())
        throw new BusinessException(CommonErrorCode.FORBIDDEN);
    }

    public long requireProjectMember(long memberId, long projectId) {
      long t = teamOf(projectId);
      requireActiveMember(memberId, t);
      return t;
    }

    public long requireProjectLeader(long memberId, long projectId) {
      long t = teamOf(projectId);
      requireLeader(memberId, t);
      return t;
    }

    public long currentLeaderOf(long teamId) {
      return jdbc.queryForObject(
          "SELECT member_id FROM team_member WHERE team_id = :t AND role = 'LEADER' AND status = 'ACTIVE'",
          Map.of("t", teamId),
          Long.class);
    }

    public boolean isActiveMember(long memberId, long teamId) {
      return role(memberId, teamId).isPresent();
    }

    public Optional<String> roleInProject(long memberId, long projectId) {
      return role(memberId, teamOf(projectId));
    }
  }

  // ---------------------------------------------------------------- C 6.3
  static class TestPaymentService implements PaymentService {
    private final NamedParameterJdbcTemplate jdbc;

    TestPaymentService(NamedParameterJdbcTemplate jdbc) {
      this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public long create(long memberId, PaymentType type, long amount, Long projectId, Long pledgeId) {
      return jdbc.queryForObject(
          """
          INSERT INTO payment (member_id, type, amount, project_id, pledge_id)
          VALUES (:m, :type, :amount, :p, :pledge) RETURNING payment_id
          """,
          new MapSqlParameterSource()
              .addValue("m", memberId)
              .addValue("type", type.name())
              .addValue("amount", amount)
              .addValue("p", projectId)
              .addValue("pledge", pledgeId),
          Long.class);
    }
  }

  static class TestLedgerService implements LedgerService {
    private final NamedParameterJdbcTemplate jdbc;

    TestLedgerService(NamedParameterJdbcTemplate jdbc) {
      this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public long move(
        TransferType type, Long fromWalletId, long toWalletId, long amount, TransferCause cause) {
      TreeSet<Long> ids = new TreeSet<>();
      if (fromWalletId != null) ids.add(fromWalletId);
      ids.add(toWalletId);
      jdbc.queryForList(
          "SELECT wallet_id FROM wallet WHERE wallet_id IN (:ids) ORDER BY wallet_id FOR UPDATE",
          Map.of("ids", new ArrayList<>(ids)),
          Long.class);
      if (fromWalletId != null) {
        int n =
            jdbc.update(
                "UPDATE wallet SET balance = balance - :a WHERE wallet_id = :w AND balance >= :a",
                Map.of("a", amount, "w", fromWalletId));
        if (n == 0) throw new BusinessException(TestWalletError.INSUFFICIENT_BALANCE);
      }
      jdbc.update(
          "UPDATE wallet SET balance = balance + :a WHERE wallet_id = :w",
          Map.of("a", amount, "w", toWalletId));
      return jdbc.queryForObject(
          """
          INSERT INTO transfer (type, amount, from_wallet_id, to_wallet_id, payment_id, refund_id, settlement_id)
          VALUES (:type, :a, :from, :to, :pay, :ref, :set) RETURNING transfer_id
          """,
          new MapSqlParameterSource()
              .addValue("type", type.name())
              .addValue("a", amount)
              .addValue("from", fromWalletId)
              .addValue("to", toWalletId)
              .addValue("pay", cause.paymentId())
              .addValue("ref", cause.refundId())
              .addValue("set", cause.settlementId()),
          Long.class);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public List<Long> moveAll(List<TransferCommand> commands) {
      List<Long> out = new ArrayList<>();
      for (TransferCommand c : commands)
        out.add(move(c.type(), c.fromWalletId(), c.toWalletId(), c.amount(), c.cause()));
      return out;
    }
  }

  static class TestIdempotencyService implements IdempotencyService {
    private final NamedParameterJdbcTemplate jdbc;

    TestIdempotencyService(NamedParameterJdbcTemplate jdbc) {
      this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<StoredResult> acquire(String key, long memberId, RequestAction action) {
      int inserted =
          jdbc.update(
              """
              INSERT INTO request_key (request_key, member_id, action) VALUES (:k, :m, :a)
              ON CONFLICT (request_key) DO NOTHING
              """,
              Map.of("k", key, "m", memberId, "a", action.name()));
      if (inserted == 1) return Optional.empty();
      return jdbc
          .query(
              "SELECT member_id, action, status, result_type, result_id FROM request_key WHERE request_key = :k",
              Map.of("k", key),
              (rs, i) -> {
                if (rs.getLong("member_id") != memberId || !action.name().equals(rs.getString("action")))
                  throw new BusinessException(CommonErrorCode.REQUEST_KEY_MISMATCH);
                if ("PROCESSING".equals(rs.getString("status")))
                  throw new BusinessException(CommonErrorCode.REQUEST_IN_PROGRESS);
                return new StoredResult(
                    rs.getString("status"),
                    rs.getString("result_type"),
                    rs.getObject("result_id", Long.class));
              })
          .stream()
          .findFirst();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void succeed(String key, String resultType, long resultId) {
      jdbc.update(
          """
          UPDATE request_key SET status = 'SUCCEEDED', result_type = :t, result_id = :id,
                 updated_at = clock_timestamp() WHERE request_key = :k
          """,
          Map.of("k", key, "t", resultType, "id", resultId));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(String key, long memberId, RequestAction action, String errorCode) {
      jdbc.update(
          """
          INSERT INTO request_key (request_key, member_id, action, status, result_type)
          VALUES (:k, :m, :a, 'FAILED', :c)
          ON CONFLICT (request_key) DO UPDATE
             SET status = 'FAILED', result_type = :c, updated_at = clock_timestamp()
           WHERE request_key.member_id = :m
          """,
          Map.of("k", key, "m", memberId, "a", action.name(), "c", errorCode));
    }
  }
}
