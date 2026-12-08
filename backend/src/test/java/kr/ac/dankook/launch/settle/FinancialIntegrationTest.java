package kr.ac.dankook.launch.settle;

import static org.assertj.core.api.Assertions.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import kr.ac.dankook.launch.common.code.RefundReason;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.pledge.CancelTxService.CancelCommand;
import kr.ac.dankook.launch.pledge.PledgeTxService.PledgeCommand;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.settle.support.FinancialIntegrationSupport;
import kr.ac.dankook.launch.support.Concurrency;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 실제 B/C/D Bean만 사용한다. B의 PledgeTestPorts를 import하지 않는다. */
class FinancialIntegrationTest extends FinancialIntegrationSupport {
    @Autowired ClosingService closing;

    @Test
    void registrationRefundReturnsToOriginalPayerAndDuplicateDoesNotPayAgain() {
        long payer = member(30000), another = member(30000), project = project(10000, false);
        long payment = regFee(payer, project);
        long platformBefore = wallets.balanceOf(wallets.platformWalletId());
        long refund = tx.execute(s -> refunds.refundImmediately(payment, RefundReason.REVIEW_REJECTED));
        assertThat(balance(payer)).isEqualTo(30000);
        assertThat(balance(another)).isEqualTo(30000);
        assertThat(wallets.balanceOf(wallets.platformWalletId())).isEqualTo(platformBefore-10000);
        assertThat(count("SELECT count(*) FROM transfer WHERE refund_id=:id", Map.of("id", refund))).isEqualTo(1);
        assertThatThrownBy(() -> tx.execute(s -> refunds.refundImmediately(payment, RefundReason.REVIEW_REJECTED)))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(SettleErrorCode.ALREADY_REFUNDED));
        assertThat(balance(payer)).isEqualTo(30000);
    }

    @Test
    void callerFailureAfterSuccessfulRefundRollsBackWalletLedgerAndRefund() {
        long payer = member(30000), project = project(10000, false), payment = regFee(payer, project);
        long platformBefore = wallets.balanceOf(wallets.platformWalletId());
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            refunds.refundImmediately(payment, RefundReason.REVIEW_REJECTED);
            assertThat(balance(payer)).isEqualTo(30000);
            throw new IllegalStateException("caller failed after refund");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(balance(payer)).isEqualTo(20000);
        assertThat(wallets.balanceOf(wallets.platformWalletId())).isEqualTo(platformBefore);
        assertThat(count("SELECT count(*) FROM refund WHERE payment_id=:id", Map.of("id", payment))).isZero();
    }

    @Test
    void cancelAndConcurrentReplayRestoreExactlyOneSeatAndOneRefund() throws Exception {
        long member = member(30000), project = project(10000, true);
        var pledge = pledge(member, project, 5000, true);
        var command = new CancelCommand(member, pledge.pledgeId(), key());
        var results = Concurrency.run(2, i -> () -> cancelFacade.cancel(command));
        assertThat(results).allMatch(Concurrency.Result::ok);
        long refund = results.getFirst().value().refundId();
        assertThat(results).allSatisfy(r -> assertThat(r.value().refundId()).isEqualTo(refund));
        assertThat(balance(member)).isEqualTo(30000);
        assertThat(wallets.balanceOf(wallets.projectWalletId(project))).isZero();
        assertThat(pledgeStatus(pledge.pledgeId())).isEqualTo("CANCELED");
        assertThat(count("SELECT remaining FROM benefit WHERE project_id=:id", Map.of("id", project))).isEqualTo(10);
        assertThat(count("SELECT count(*) FROM transfer WHERE refund_id=:id", Map.of("id", refund))).isEqualTo(1);
    }

    @Test
    void cancellationCallerFailureRestoresPledgeSeatRequestKeyAndBalances() {
        long member = member(30000), project = project(10000, true);
        var pledge = pledge(member, project, 5000, true);
        String requestKey = key();
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            cancellations.cancel(new CancelCommand(member, pledge.pledgeId(), requestKey));
            throw new IllegalStateException("caller failed after cancellation");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(balance(member)).isEqualTo(25000);
        assertThat(wallets.balanceOf(wallets.projectWalletId(project))).isEqualTo(5000);
        assertThat(pledgeStatus(pledge.pledgeId())).isEqualTo("PAID");
        assertThat(count("SELECT remaining FROM benefit WHERE project_id=:id", Map.of("id", project))).isEqualTo(9);
        assertThat(count("SELECT count(*) FROM request_key WHERE request_key=:key", Map.of("key", requestKey))).isZero();
        assertThat(count("SELECT count(*) FROM refund WHERE payment_id=:id", Map.of("id", paymentOf(pledge.pledgeId())))).isZero();
    }

    @Test
    void TS04ClosingWaitsForRealPledgeThenRejectsNewPledgeAndCancellation() throws Exception {
        long member = member(30000), project = project(5000, false);
        jdbc.update("UPDATE project SET end_at=clock_timestamp()+interval '3 seconds' WHERE project_id=:id", Map.of("id", project));
        CountDownLatch held = new CountDownLatch(1), release = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var funding = pool.submit(() -> tx.execute(s -> {
                var result = pledge(member, project, 5000, false);
                held.countDown();
                await(release);
                return result;
            }));
            try {
                assertThat(held.await(5, TimeUnit.SECONDS)).isTrue();
                awaitCondition(() -> Boolean.TRUE.equals(jdbc.queryForObject(
                        "SELECT end_at<=clock_timestamp() FROM project WHERE project_id=:id", Map.of("id", project), Boolean.class)));
                var judgment = pool.submit(() -> closing.closeDueProjects());
                // 실제 DB 잠금 대기를 관측한 후에만 후원 트랜잭션을 해제한다.
                awaitCondition(() -> count("""
                        SELECT count(*) FROM pg_stat_activity
                         WHERE datname=current_database() AND wait_event_type='Lock'
                           AND query LIKE '%FOR UPDATE%' AND query LIKE '%FROM project%'
                        """, Map.of()) > 0);
                assertThat(judgment.isDone()).isFalse();
                release.countDown();
                var result = funding.get(5, TimeUnit.SECONDS);
                judgment.get(5, TimeUnit.SECONDS);
                assertThat(count("SELECT confirmed_amount FROM project WHERE project_id=:id", Map.of("id", project))).isEqualTo(5000);
                assertThatThrownBy(() -> pledges.pledge(new PledgeCommand(member, project, 1000, List.of(), key())))
                        .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code().name()).isEqualTo("PROJECT_NOT_OPEN"));
                assertThatThrownBy(() -> cancellations.cancel(new CancelCommand(member, result.pledgeId(), key())))
                        .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code().name()).isEqualTo("PLEDGE_NOT_CANCELABLE"));
            } finally { release.countDown(); }
        }
    }

    private static void await(CountDownLatch latch) {
        try { if (!latch.await(10, TimeUnit.SECONDS)) throw new AssertionError("Latch timeout"); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new AssertionError(e); }
    }

    private static void awaitCondition(BooleanSupplier condition) throws InterruptedException {
        long end = System.nanoTime() + Duration.ofSeconds(8).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() >= end) throw new AssertionError("DB condition timeout");
            Thread.sleep(20);
        }
    }
}
