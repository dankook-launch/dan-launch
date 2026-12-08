package kr.ac.dankook.launch.settle.closing;

import static org.assertj.core.api.Assertions.*;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import kr.ac.dankook.launch.common.code.RefundReason;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.port.RefundService;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import kr.ac.dankook.launch.settle.refund.RefundServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** D 전용 SQL fixture. C 원장/A·B 업무 API를 대체하거나 검증하지 않는다. */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
class ClosingIntegrationTest {
    @Container @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired JdbcTemplate jdbc;
    @Autowired ClosingService closing;
    @Autowired ProjectClosingWorker worker;
    @Autowired RefundService refunds;
    @Autowired TransactionTemplate tx;
    @Autowired ApplicationContext context;
    long member;
    long team;

    @BeforeEach
    void fixture() {
        // 전용 컨테이너 내 테스트만 초기화한다. append-only 행의 DELETE는 사용하지 않는다.
        jdbc.execute("TRUNCATE team, member RESTART IDENTITY CASCADE");
        member = jdbc.queryForObject("""
                INSERT INTO member(email,password_hash,name,privacy_consent_at)
                VALUES (?, 'hash', 'D test', clock_timestamp()) RETURNING member_id
                """, Long.class, UUID.randomUUID() + "@test.local");
        team = jdbc.queryForObject("INSERT INTO team(name) VALUES ('D test') RETURNING team_id", Long.class);
        jdbc.update("INSERT INTO wallet(owner_type,member_id) VALUES ('MEMBER',?)", member);
        jdbc.update("INSERT INTO wallet(owner_type) VALUES ('PLATFORM')");
    }

    long project(long goal, long balance) {
        long id = jdbc.queryForObject("""
                INSERT INTO project(team_id,name,tagline,category,image_url,video_url,
                    problem_description,progress_stage,goal_amount,start_at,end_at,
                    release_due_date,status,benefit_policy)
                VALUES (?, 'test', 'test', 'DIGITAL', 'image', 'video', 'problem', 'PROTOTYPE', ?,
                    clock_timestamp()-interval '2 days', clock_timestamp()-interval '1 day',
                    current_date+30, 'ONGOING', 'CUMULATIVE') RETURNING project_id
                """, Long.class, team, goal);
        jdbc.update("INSERT INTO wallet(owner_type,project_id,balance) VALUES ('PROJECT',?,?)", id, balance);
        return id;
    }

    long pledge(long project, long amount, String status) {
        long id = jdbc.queryForObject("""
                INSERT INTO pledge(member_id,project_id,amount,status,canceled_at)
                VALUES (?,?,?,?,CASE WHEN ?='CANCELED' THEN clock_timestamp() END) RETURNING pledge_id
                """, Long.class, member, project, amount, status, status);
        return jdbc.queryForObject("""
                INSERT INTO payment(member_id,type,amount,pledge_id)
                VALUES (?,'PLEDGE',?,?) RETURNING payment_id
                """, Long.class, member, amount, id);
    }

    long count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Long.class);
    }

    String state(long project) {
        return jdbc.queryForObject("SELECT status FROM project WHERE project_id=?", String.class, project);
    }

    @Test
    void successCreatesAuditableSettlementOnceWithoutPaying() {
        long id = project(150000, 180000);
        for (int i = 0; i < 3; i++) pledge(id, 60000, "PAID");
        pledge(id, 9000, "CANCELED");
        pledge(id, 8000, "REFUNDED");
        closing.closeDueProjects();
        closing.closeDueProjects();
        assertThat(state(id)).isEqualTo("SUCCEEDED");
        assertThat(jdbc.queryForMap("SELECT gross_amount,fee_amount,net_amount,status FROM settlement"))
                .containsEntry("gross_amount", 180000L).containsEntry("fee_amount", 10800L)
                .containsEntry("net_amount", 169200L).containsEntry("status", "PENDING");
        assertThat(count("settlement_item")).isEqualTo(3);
        assertThat(count("job")).isEqualTo(1);
        assertThat(count("refund")).isZero();
        assertThat(count("transfer")).isZero();
        assertThat(jdbc.queryForObject("SELECT balance FROM wallet WHERE project_id=?", Long.class, id))
                .isEqualTo(180000);
    }

    @Test
    void exactGoalSucceedsAndFractionalFeeIsFloored() {
        long id = project(1001, 1001);
        pledge(id, 1001, "PAID");
        closing.closeDueProjects();
        assertThat(state(id)).isEqualTo("SUCCEEDED");
        assertThat(jdbc.queryForMap("SELECT fee_amount,net_amount FROM settlement"))
                .containsEntry("fee_amount", 60L).containsEntry("net_amount", 941L);
    }

    @Test
    void failedProjectRegistersOnlyPaidPledgesAndZeroPledgesAreValid() {
        long id = project(10000, 2000);
        pledge(id, 2000, "PAID");
        pledge(id, 3000, "CANCELED");
        pledge(id, 4000, "REFUNDED");
        long empty = project(10000, 0);
        closing.closeDueProjects();
        closing.closeDueProjects();
        assertThat(state(id)).isEqualTo("FAILED");
        assertThat(state(empty)).isEqualTo("FAILED");
        assertThat(jdbc.queryForMap("SELECT amount,reason,status,attempt_count FROM refund"))
                .containsEntry("amount", 2000L).containsEntry("reason", "FUNDING_FAILED")
                .containsEntry("status", "PENDING").containsEntry("attempt_count", 0);
        assertThat(count("settlement")).isZero();
        assertThat(count("job")).isEqualTo(2);
    }

    @Test
    void notDueAndAlreadyJudgedCandidatesAreIgnored() {
        long id = project(1000, 0);
        jdbc.update("UPDATE project SET end_at=clock_timestamp()+interval '1 day' WHERE project_id=?", id);
        tx.executeWithoutResult(s -> worker.close(id));
        closing.closeDueProjects();
        assertThat(state(id)).isEqualTo("ONGOING");
        assertThat(count("job")).isZero();
    }

    @Test
    void balanceMismatchRecordsFailureAfterRollbackAndContinuesOtherProjects() {
        long broken = project(1000, 9999);
        pledge(broken, 1000, "PAID");
        long healthy = project(1000, 1000);
        pledge(healthy, 1000, "PAID");
        closing.closeDueProjects();
        assertThat(state(broken)).isEqualTo("ONGOING");
        assertThat(jdbc.queryForObject("SELECT confirmed_amount FROM project WHERE project_id=?", Long.class, broken)).isNull();
        assertThat(state(healthy)).isEqualTo("SUCCEEDED");
        assertThat(jdbc.queryForObject("SELECT status FROM job WHERE project_id=?", String.class, broken))
                .isEqualTo("PARTIAL_FAIL");
        jdbc.update("UPDATE wallet SET balance=1000 WHERE project_id=?", broken);
        closing.closeDueProjects();
        assertThat(state(broken)).isEqualTo("SUCCEEDED");
        assertThat(count("settlement")).isEqualTo(2);
        assertThat(count("job")).isEqualTo(3);
    }

    @Test
    void invalidPaymentAmountRollsBackJudgmentSettlementAndItemsTogether() {
        long id = project(1000, 2000);
        long payment = pledge(id, 2000, "PAID");
        jdbc.update("UPDATE payment SET amount=1000 WHERE payment_id=?", payment);
        closing.closeDueProjects();
        assertThat(state(id)).isEqualTo("ONGOING");
        assertThat(count("settlement")).isZero();
        assertThat(count("settlement_item")).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM job", String.class)).isEqualTo("PARTIAL_FAIL");
    }

    @Test
    void concurrentClosingCreatesOneJudgmentAndSettlement() throws Exception {
        long id = project(1000, 2000);
        pledge(id, 2000, "PAID");
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> { await(start); tx.executeWithoutResult(s -> worker.close(id)); });
            var second = pool.submit(() -> { await(start); tx.executeWithoutResult(s -> worker.close(id)); });
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }
        assertThat(count("settlement")).isEqualTo(1);
        assertThat(count("settlement_item")).isEqualTo(1);
        assertThat(count("job")).isEqualTo(1);
    }

    @Test
    void closingWaitsForSharedProjectLockAndIncludesCommittedPledge() throws Exception {
        // B 포트 미구현: SQL로 동일 잠금 규약을 재현한다. 전체 TS-04는 별도 통합 필요.
        long id = project(1000, 0);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch closingStarted = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var funding = pool.submit(() -> tx.executeWithoutResult(s -> {
                jdbc.queryForObject("SELECT project_id FROM project WHERE project_id=? FOR SHARE", Long.class, id);
                pledge(id, 2000, "PAID");
                jdbc.update("UPDATE wallet SET balance=2000 WHERE project_id=?", id);
                locked.countDown();
                await(release);
            }));
            try {
                assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
                var judgment = pool.submit(() -> {
                    closingStarted.countDown();
                    closing.closeDueProjects();
                });
                assertThat(closingStarted.await(5, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> judgment.get(200, TimeUnit.MILLISECONDS))
                        .isInstanceOf(java.util.concurrent.TimeoutException.class);
                release.countDown();
                funding.get(10, TimeUnit.SECONDS);
                judgment.get(10, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
        }
        assertThat(state(id)).isEqualTo("SUCCEEDED");
        assertThat(jdbc.queryForObject("SELECT confirmed_amount FROM project WHERE project_id=?", Long.class, id))
                .isEqualTo(2000);
    }

    @Test
    void refundBeanIsUniqueAndTransactionBoundariesAreEnforced() {
        assertThat(context.getBeansOfType(RefundService.class)).hasSize(1);
        assertThat(refunds).isInstanceOf(RefundServiceImpl.class);
        assertThatThrownBy(() -> refunds.refundImmediately(1, RefundReason.CANCEL))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> worker.close(1)).isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> closing.closeDueProjects()))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(context.getBeansOfType(ClosingScheduler.class)).isEmpty();
    }

    @Test
    void realDuplicateConstraintMapsToAlreadyRefundedAndRollsBackCaller() {
        long id = project(10000, 2000);
        long payment = pledge(id, 2000, "PAID");
        jdbc.update("INSERT INTO refund(payment_id,amount,reason) VALUES (?,2000,'CANCEL')", payment);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            jdbc.update("UPDATE team SET name='changed' WHERE team_id=?", team);
            refunds.refundImmediately(payment, RefundReason.CANCEL);
        })).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(SettleErrorCode.ALREADY_REFUNDED));
        assertThat(jdbc.queryForObject("SELECT name FROM team WHERE team_id=?", String.class, team)).isEqualTo("D test");
        assertThat(count("refund")).isEqualTo(1);
    }

    @Test
    void insufficientProjectBalanceRollsBackPendingRefundAndCallerChanges() {
        long id = project(10000, 2000);
        long payment = pledge(id, 2000, "PAID");
        jdbc.update("UPDATE wallet SET balance=0 WHERE project_id=?", id);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            jdbc.update("UPDATE team SET name='changed' WHERE team_id=?", team);
            refunds.refundImmediately(payment, RefundReason.CANCEL);
        })).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code().name()).isEqualTo("INSUFFICIENT_BALANCE"));
        assertThat(count("refund")).isZero();
        assertThat(jdbc.queryForObject("SELECT name FROM team WHERE team_id=?", String.class, team)).isEqualTo("D test");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new AssertionError("Latch timeout");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }
}
