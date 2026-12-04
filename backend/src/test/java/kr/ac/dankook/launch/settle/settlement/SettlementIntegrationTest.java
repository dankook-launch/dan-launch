package kr.ac.dankook.launch.settle.settlement;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.*;
import java.util.concurrent.*;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.settle.FaultInjector;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.settle.support.FinancialIntegrationSupport;
import kr.ac.dankook.launch.support.Concurrency;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;

@Import(SettlementIntegrationTest.TestPorts.class)
class SettlementIntegrationTest extends FinancialIntegrationSupport {
    @Autowired SettlementService settlements;
    @Autowired SettlementWorker worker;
    @Autowired SettlementRepository repository;
    @Autowired ClosingService closing;
    @Autowired TestFaults faults;
    @Autowired kr.ac.dankook.launch.settle.refund.RefundBatchService refundsBatch;

    @TestConfiguration
    static class TestPorts {
        // A 미구현: 지급 시점 대표 조회 계약만 테스트용으로 제공한다. B/C/D는 실제 구현이다.
        @Bean TeamAuthorization settlementTestTeams(NamedParameterJdbcTemplate jdbc) {
            return new TeamAuthorization() {
                public long currentLeaderOf(long team) {
                    return jdbc.queryForObject("SELECT member_id FROM team_member WHERE team_id=:id AND status='ACTIVE' AND role='LEADER'",Map.of("id",team),Long.class);
                }
                public void requireActiveMember(long m,long t) { throw new UnsupportedOperationException(); }
                public void requireLeader(long m,long t) { throw new UnsupportedOperationException(); }
                public long requireProjectMember(long m,long p) { throw new UnsupportedOperationException(); }
                public long requireProjectLeader(long m,long p) { throw new UnsupportedOperationException(); }
                public boolean isActiveMember(long m,long t) { throw new UnsupportedOperationException(); }
                public Optional<String> roleInProject(long m,long p) { throw new UnsupportedOperationException(); }
            };
        }
        @Bean @Primary TestFaults settlementTestFaults() { return new TestFaults(); }
    }
    static class TestFaults implements FaultInjector {
        final Set<Long> failOnce=ConcurrentHashMap.newKeySet();
        public void beforeRefund(long r,long p) {}
        public void beforePayout(long id) {
            if (failOnce.remove(id)) throw new IllegalStateException("테스트 지급 실패 "+"x".repeat(600));
        }
    }
    long team(long project) { return count("SELECT team_id FROM project WHERE project_id=:id",Map.of("id",project)); }
    void leader(long project,long member) {
        jdbc.update("INSERT INTO team_member(team_id,member_id,role,status) VALUES (:team,:member,'LEADER','ACTIVE')",
                Map.of("team",team(project),"member",member));
    }
    long close(long project) {
        expire(project); closing.closeDueProjects();
        return count("SELECT settlement_id FROM settlement WHERE project_id=:id",Map.of("id",project));
    }
    long prepared(long amount) {
        long p=project(1000,false), m=member(amount);
        leader(p,member(0)); pledge(m,p,amount,false); return close(p);
    }
    long transfers(long id) { return count("SELECT count(*) FROM transfer WHERE settlement_id=:id",Map.of("id",id)); }

    @Test void schedulerClosesThenAutomaticallyPaysPendingAndDoesNotPayTwice() {
        long project=project(1000,false), recipient=member(0);
        leader(project,recipient); pledge(member(10000),project,10000,false); expire(project);
        var scheduler=new kr.ac.dankook.launch.settle.closing.ClosingScheduler(closing,refundsBatch,settlements);
        scheduler.tick();
        long id=count("SELECT settlement_id FROM settlement WHERE project_id=:id",Map.of("id",project));
        assertThat(repository.result(id).status()).isEqualTo("PAID");
        assertThat(balance(recipient)).isEqualTo(9400);
        scheduler.tick();
        assertThat(transfers(id)).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM job WHERE project_id=:id AND job_type='SETTLE'",Map.of("id",project))).isEqualTo(1);
    }

    @Test void inconsistentIncludedPaymentPreventsAnyTransferAndCanBeRetriedAfterRepair() {
        long id=prepared(10000);
        jdbc.update("UPDATE settlement_item SET included_amount=9999 WHERE settlement_id=:id",Map.of("id",id));
        try {
            assertThat(settlements.retry(id).status()).isEqualTo("FAILED");
            assertThat(transfers(id)).isZero();
        } finally { jdbc.update("UPDATE settlement_item SET included_amount=10000 WHERE settlement_id=:id",Map.of("id",id)); }
        assertThat(settlements.retry(id).status()).isEqualTo("PAID");
    }

    @Test void TS07PaysCurrentLeaderFeeAndNetExactlyOnceWithAdminApiGuards() throws Exception {
        long project=project(150000,false), oldLeader=member(0), recipient=member(0);
        leader(project,oldLeader);
        for(int i=0;i<3;i++) pledge(member(60000),project,60000,false);
        long id=close(project), platformBefore=wallets.balanceOf(wallets.platformWalletId());
        tx.executeWithoutResult(s -> {
            jdbc.queryForObject("SELECT team_id FROM team WHERE team_id=:id FOR UPDATE",Map.of("id",team(project)),Long.class);
            jdbc.update("UPDATE team_member SET role='MEMBER' WHERE team_id=:id",Map.of("id",team(project)));
            leader(project,recipient);
        });
        String url="/api/admin/settlements/"+id+"/retry";
        mvc.perform(post(url).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(post(url).with(user("user").roles("USER")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(url).with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
        mvc.perform(post(url).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID")).andExpect(jsonPath("$.lastError").isEmpty());
        assertThat(balance(oldLeader)).isZero(); assertThat(balance(recipient)).isEqualTo(169200);
        assertThat(wallets.balanceOf(wallets.platformWalletId())-platformBefore).isEqualTo(10800);
        assertThat(wallets.balanceOf(wallets.projectWalletId(project))).isZero();
        assertThat(transfers(id)).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM settlement_item WHERE settlement_id=:id",Map.of("id",id))).isEqualTo(3);
        mvc.perform(post(url).with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_RETRYABLE"));
        mvc.perform(post("/api/admin/settlements/9223372036854775807/retry").with(user("admin").roles("ADMIN")).with(csrf()))
                .andExpect(status().isNotFound());
        assertThat(transfers(id)).isEqualTo(2);
    }

    @Test void zeroFeeOmitsFeeTransferAndFloorsFractionalWon() {
        long project=project(1000,false), recipient=member(0);
        leader(project,recipient);
        jdbc.update("UPDATE project SET fee_rate=0 WHERE project_id=:id",Map.of("id",project));
        pledge(member(1001),project,1001,false);
        long id=close(project);
        assertThat(settlements.retry(id).status()).isEqualTo("PAID");
        assertThat(balance(recipient)).isEqualTo(1001);
        assertThat(transfers(id)).isEqualTo(1);
        long fractional=prepared(1001);
        assertThat(settlements.retry(fractional).status()).isEqualTo("PAID");
        assertThat(count("SELECT fee_amount FROM settlement WHERE settlement_id=:id",Map.of("id",fractional))).isEqualTo(60);
    }

    @Test void failureAfterBothTransfersRollsBackAllMoneyAndSeparatelyRecordsFailedJob() {
        long id=prepared(10000), project=repository.target(id).projectId();
        long platformBefore=wallets.balanceOf(wallets.platformWalletId());
        jdbc.getJdbcTemplate().execute("CREATE FUNCTION d_test_fail_paid() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'test after both transfers'; END $$");
        jdbc.getJdbcTemplate().execute("CREATE TRIGGER d_test_paid BEFORE UPDATE ON settlement FOR EACH ROW WHEN (NEW.settlement_id="+id+" AND NEW.status='PAID') EXECUTE FUNCTION d_test_fail_paid()");
        try {
            assertThat(settlements.retry(id).status()).isEqualTo("FAILED");
            assertThat(transfers(id)).isZero();
            assertThat(wallets.balanceOf(wallets.platformWalletId())).isEqualTo(platformBefore);
            assertThat(wallets.balanceOf(wallets.projectWalletId(project))).isEqualTo(10000);
            assertThat(jdbc.queryForMap("SELECT status,completed_count,failed_count FROM job WHERE project_id=:id AND job_type='SETTLE'",Map.of("id",project)))
                    .containsEntry("status","PARTIAL_FAIL").containsEntry("completed_count",0).containsEntry("failed_count",1);
        } finally {
            jdbc.getJdbcTemplate().execute("DROP TRIGGER d_test_paid ON settlement");
            jdbc.getJdbcTemplate().execute("DROP FUNCTION d_test_fail_paid()");
        }
        assertThat(settlements.retry(id)).isEqualTo(new SettlementRepository.Result("PAID",null));
        assertThat(transfers(id)).isEqualTo(2);
    }

    @Test void failureIsBoundedAndOnlyManualRetryIncludesFailed() {
        long id=prepared(10000); faults.failOnce.add(id);
        assertThat(settlements.retry(id).status()).isEqualTo("FAILED");
        assertThat(repository.result(id).lastError()).hasSize(500);
        assertThat(repository.pending()).doesNotContain(id);
        assertThat(tx.<SettlementWorker.Outcome>execute(s -> worker.pay(id,false))).isEqualTo(SettlementWorker.Outcome.SKIPPED_FAILED);
        assertThat(transfers(id)).isZero();
        assertThat(settlements.retry(id).status()).isEqualTo("PAID");
        assertThatThrownBy(() -> worker.pay(id,true)).isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> tx.execute(s -> settlements.retry(id))).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test void concurrentPayoutHasOnlyOneFeeAndPayoutAndLateFailureCannotOverwritePaid() throws Exception {
        long id=prepared(10000);
        var outcomes=Concurrency.run(2,i -> () -> tx.execute(s -> worker.pay(id,true)));
        assertThat(outcomes).allMatch(Concurrency.Result::ok);
        assertThat(outcomes.stream().map(Concurrency.Result::value)).containsExactlyInAnyOrder(
                SettlementWorker.Outcome.PAID,SettlementWorker.Outcome.ALREADY_PAID);
        assertThat(transfers(id)).isEqualTo(2);
        tx.executeWithoutResult(s -> repository.fail(id,"늦은 실패"));
        assertThat(repository.result(id)).isEqualTo(new SettlementRepository.Result("PAID",null));
    }

    @Test void payoutWaitsForTeamDelegationCommitThenUsesNewLeader() throws Exception {
        long id=prepared(10000), project=repository.target(id).projectId(), team=team(project), next=member(0);
        CountDownLatch locked=new CountDownLatch(1), release=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var delegation=pool.submit(() -> tx.executeWithoutResult(s -> {
                jdbc.queryForObject("SELECT team_id FROM team WHERE team_id=:id FOR UPDATE",Map.of("id",team),Long.class);
                jdbc.update("UPDATE team_member SET role='MEMBER' WHERE team_id=:id",Map.of("id",team));
                leader(project,next); locked.countDown();
                try { if(!release.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("test timeout"); }
                catch(InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
            }));
            assertThat(locked.await(10,TimeUnit.SECONDS)).isTrue();
            var payout=pool.submit(() -> tx.execute(s -> worker.pay(id,true)));
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            boolean waiting=false;
            while(System.nanoTime()<deadline) {
                waiting=count("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type='Lock' AND query LIKE 'SELECT team_id FROM team%FOR UPDATE%'",Map.of())>0;
                if(waiting) break;
                Thread.sleep(20);
            }
            assertThat(waiting).isTrue(); assertThat(payout.isDone()).isFalse();
            release.countDown(); delegation.get(10,TimeUnit.SECONDS);
            assertThat(payout.get(10,TimeUnit.SECONDS)).isEqualTo(SettlementWorker.Outcome.PAID);
            assertThat(balance(next)).isEqualTo(9400);
        } finally { release.countDown(); pool.shutdownNow(); pool.awaitTermination(10,TimeUnit.SECONDS); }
    }
}
