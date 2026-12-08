package kr.ac.dankook.launch.settle.refund;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import kr.ac.dankook.launch.common.code.RefundReason;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.settle.FaultInjector;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.settle.closing.ClosingScheduler;
import kr.ac.dankook.launch.settle.operations.OperationsQueryService;
import kr.ac.dankook.launch.settle.support.FinancialIntegrationSupport;
import kr.ac.dankook.launch.support.Concurrency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.transaction.IllegalTransactionStateException;

@Import(RefundBatchIntegrationTest.FaultConfig.class)
class RefundBatchIntegrationTest extends FinancialIntegrationSupport {
    @Autowired ClosingService closing;
    @Autowired kr.ac.dankook.launch.settle.settlement.SettlementService settlements;
    @Autowired RefundBatchService batch;
    @Autowired RefundBatchWorker worker;
    @Autowired RefundBatchRepository repository;
    @Autowired TestFaults faults;
    @Autowired OperationsQueryService operations;

    @TestConfiguration
    static class FaultConfig {
        @Bean @Primary TestFaults testRefundFaults() { return new TestFaults(); }
    }
    static class TestFaults implements FaultInjector {
        final Set<Long> failOnce = ConcurrentHashMap.newKeySet();
        public void beforeRefund(long refundId, long paymentId) {
            if (failOnce.remove(paymentId)) throw new IllegalStateException("테스트 환불 실패 " + "x".repeat(600));
        }
        public void beforePayout(long settlementId) {}
    }

    @BeforeEach void resetFaults() { faults.failOnce.clear(); }

    long refundOf(long payment) {
        return count("SELECT refund_id FROM refund WHERE payment_id=:id", Map.of("id", payment));
    }
    String refundStatus(long refund) {
        return jdbc.queryForObject("SELECT status FROM refund WHERE refund_id=:id", Map.of("id", refund), String.class);
    }

    @Test
    void TS08OneFailureRollsBackOnlyThatRefundAndAdminRetryCompletesIt() {
        long project = project(100000, true);
        long first = member(30000), second = member(30000), third = member(30000);
        long fee = regFee(first, project);
        var p1 = pledge(first, project, 5000, true);
        var p2 = pledge(second, project, 5000, true);
        var p3 = pledge(third, project, 5000, true);
        expire(project); closing.closeDueProjects();
        long payment2 = paymentOf(p2.pledgeId()), refund2 = refundOf(payment2);
        faults.failOnce.add(payment2);
        batch.runPending();
        assertThat(balance(first)).isEqualTo(20000); // 등록비는 반환하지 않는다.
        assertThat(balance(second)).isEqualTo(25000);
        assertThat(balance(third)).isEqualTo(30000);
        assertThat(wallets.balanceOf(wallets.projectWalletId(project))).isEqualTo(5000);
        assertThat(pledgeStatus(p1.pledgeId())).isEqualTo("REFUNDED");
        assertThat(pledgeStatus(p2.pledgeId())).isEqualTo("PAID");
        assertThat(pledgeStatus(p3.pledgeId())).isEqualTo("REFUNDED");
        assertThat(refundStatus(refund2)).isEqualTo("FAILED");
        assertThat(count("SELECT char_length(last_error) FROM refund WHERE refund_id=:id", Map.of("id", refund2))).isEqualTo(500);
        assertThat(count("SELECT count(*) FROM transfer WHERE refund_id=:id", Map.of("id", refund2))).isZero();
        assertThat(count("SELECT count(*) FROM refund WHERE payment_id=:id", Map.of("id", fee))).isZero();
        assertThat(jdbc.queryForMap("""
                SELECT status,target_count,completed_count,failed_count FROM job
                 WHERE project_id=:id AND job_type='REFUND'
                """, Map.of("id", project))).containsEntry("status", "PARTIAL_FAIL")
                .containsEntry("target_count", 3).containsEntry("completed_count", 2).containsEntry("failed_count", 1);
        batch.runPending(); // FAILED는 자동 재실행 대상이 아니다.
        assertThat(count("SELECT attempt_count FROM refund WHERE refund_id=:id", Map.of("id", refund2))).isEqualTo(1);
        assertThat(batch.run(project, true)).isEqualTo(new RefundBatchService.Result(1, 0));
        assertThat(balance(second)).isEqualTo(30000);
        assertThat(wallets.balanceOf(wallets.projectWalletId(project))).isZero();
        assertThat(refundStatus(refund2)).isEqualTo("DONE");
        assertThat(pledgeStatus(p2.pledgeId())).isEqualTo("REFUNDED");
        assertThat(count("SELECT attempt_count FROM refund WHERE refund_id=:id", Map.of("id", refund2))).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT last_error FROM refund WHERE refund_id=:id", Map.of("id", refund2), String.class)).isNull();
        assertThat(batch.run(project, true)).isEqualTo(new RefundBatchService.Result(0, 0));
    }

    @Test
    void TS09ConcurrentSameRefundProducesOneTransferAndLateFailureCannotOverwriteDone() throws Exception {
        long member = member(30000), project = project(100000, false);
        var pledge = pledge(member, project, 5000, false);
        expire(project); closing.closeDueProjects();
        long refund = refundOf(paymentOf(pledge.pledgeId()));
        var results = Concurrency.run(2, i -> () -> tx.execute(s -> worker.process(refund, true)));
        assertThat(results).allMatch(Concurrency.Result::ok);
        assertThat(results.stream().map(Concurrency.Result::value)).containsExactlyInAnyOrder(
                RefundBatchWorker.Outcome.COMPLETED, RefundBatchWorker.Outcome.ALREADY_DONE);
        assertThat(balance(member)).isEqualTo(30000);
        assertThat(count("SELECT count(*) FROM transfer WHERE refund_id=:id", Map.of("id", refund))).isEqualTo(1);
        tx.executeWithoutResult(s -> repository.fail(refund, "늦게 도착한 다른 실행의 실패"));
        assertThat(refundStatus(refund)).isEqualTo("DONE");
        assertThat(count("SELECT attempt_count FROM refund WHERE refund_id=:id", Map.of("id", refund))).isEqualTo(1);
    }

    @Test
    void failureAfterLedgerInsertRollsBackMoneyAndRecordsFailureSeparately() {
        long member = member(30000), project = project(100000, false);
        var pledge = pledge(member, project, 5000, false);
        expire(project); closing.closeDueProjects();
        long refund = refundOf(paymentOf(pledge.pledgeId()));
        // 테스트 DB에만 고장 주입: 원장 이동 뒤 DONE UPDATE를 실패시킨다.
        jdbc.getJdbcTemplate().execute("""
                CREATE FUNCTION d_test_fail_refund_done() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'test failure after ledger'; END $$
                """);
        jdbc.getJdbcTemplate().execute("CREATE TRIGGER d_test_refund_done BEFORE UPDATE ON refund "
                + "FOR EACH ROW WHEN (NEW.refund_id=" + refund + " AND NEW.status='DONE') EXECUTE FUNCTION d_test_fail_refund_done()");
        try {
            assertThat(batch.run(project, false)).isEqualTo(new RefundBatchService.Result(0, 1));
            assertThat(balance(member)).isEqualTo(25000);
            assertThat(wallets.balanceOf(wallets.projectWalletId(project))).isEqualTo(5000);
            assertThat(pledgeStatus(pledge.pledgeId())).isEqualTo("PAID");
            assertThat(count("SELECT count(*) FROM transfer WHERE refund_id=:id", Map.of("id", refund))).isZero();
            assertThat(refundStatus(refund)).isEqualTo("FAILED");
        } finally {
            jdbc.getJdbcTemplate().execute("DROP TRIGGER d_test_refund_done ON refund");
            jdbc.getJdbcTemplate().execute("DROP FUNCTION d_test_fail_refund_done()");
        }
        assertThat(batch.retry(refund)).isEqualTo(new RefundBatchService.Result(1, 0));
    }

    @Test
    void administratorRetryApiEnforcesRoleCsrfStatusAndReturnsCounts() throws Exception {
        long member = member(30000), project = project(100000, false);
        var pledge = pledge(member, project, 5000, false);
        expire(project); closing.closeDueProjects();
        long refund = refundOf(paymentOf(pledge.pledgeId()));
        String url = "/api/admin/refunds/"+refund+"/retry";
        mvc.perform(post(url).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(post(url).with(user("user").roles("USER")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(url).with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(post(url).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.completed").value(1)).andExpect(jsonPath("$.failed").value(0));
        mvc.perform(post(url).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_RETRYABLE"));
        mvc.perform(post("/api/admin/operations/projects/{id}/refunds/retry", project).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.completed").value(0));
        mvc.perform(post("/api/admin/refunds/9223372036854775807/retry").with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/admin/operations/projects/9223372036854775807/refunds/retry").with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    void registrationRefundIsNeverAProjectFailureRetryTargetAndTransactionsAreEnforced() {
        long payer = member(30000), project = project(100000, false), payment = regFee(payer, project);
        long refund = tx.execute(s -> refunds.refundImmediately(payment, RefundReason.REVIEW_REJECTED));
        assertThatThrownBy(() -> batch.retry(refund)).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.code()).isEqualTo(SettleErrorCode.NOT_RETRYABLE));
        assertThatThrownBy(() -> worker.process(refund, true)).isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> batch.run(project, true))).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void operationsQueriesShowRefundCountsAndRefreshAfterRetryWithAdminOnlyAccess() throws Exception {
        long member = member(30000), project = project(100000, false);
        pledge(member, project, 5000, false);
        expire(project); closing.closeDueProjects();
        var row = operations.list(0, 100).content().stream().filter(p -> p.projectId() == project).findFirst().orElseThrow();
        assertThat(row.refund()).isEqualTo(new OperationsQueryService.RefundCounts(1, 0, 0));
        var detail = operations.detail(project);
        assertThat(detail.refunds()).hasSize(1);
        assertThat(detail.settlement()).isNull();
        assertThat(detail.jobs()).hasSize(1);
        mvc.perform(get("/api/admin/operations")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/operations").with(user("user").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/operations/projects/{id}", project).with(user("user").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/operations").with(user("admin").roles("ADMIN")).param("page", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/operations").with(user("admin").roles("ADMIN")).param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/operations").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content").isArray());
        mvc.perform(get("/api/admin/operations/projects/9223372036854775807").with(user("admin").roles("ADMIN"))).andExpect(status().isNotFound());
        batch.run(project, true);
        mvc.perform(get("/api/admin/operations/projects/{id}", project).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.project.projectId").value(project))
                .andExpect(jsonPath("$.refunds[0].status").value("DONE"))
                .andExpect(jsonPath("$.refunds[0].attemptCount").value(1)).andExpect(jsonPath("$.jobs.length()").value(2));
    }

    @Test
    void operationsSettlementDetailsAreProjectScopedAndRemainUnpaid() {
        long member = member(30000), project = project(10000, false);
        pledge(member, project, 6000, false);
        pledge(member, project, 6000, false);
        expire(project); closing.closeDueProjects();
        var detail = operations.detail(project);
        assertThat(detail.refunds()).isEmpty();
        assertThat(detail.settlement().grossAmount()).isEqualTo(12000);
        assertThat(detail.settlement().feeAmount()).isEqualTo(720);
        assertThat(detail.settlement().netAmount()).isEqualTo(11280);
        assertThat(detail.settlement().status()).isEqualTo("PENDING");
        assertThat(detail.settlementItems()).hasSize(2).allSatisfy(i -> assertThat(i.amount()).isEqualTo(6000));
        assertThat(detail.settlementTransfers()).isEmpty();
    }

    @Test
    void schedulerTickClosesThenProcessesOnlyPendingRefunds() {
        long member = member(30000), project = project(100000, false);
        var pledge = pledge(member, project, 5000, false);
        expire(project);
        new ClosingScheduler(closing, batch, settlements).tick();
        assertThat(pledgeStatus(pledge.pledgeId())).isEqualTo("REFUNDED");
        assertThat(balance(member)).isEqualTo(30000);
        assertThat(operations.detail(project).jobs()).extracting(OperationsQueryService.Job::jobType)
                .containsExactly("REFUND", "CLOSE");
    }
}
