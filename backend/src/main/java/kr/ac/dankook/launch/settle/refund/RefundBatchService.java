package kr.ac.dankook.launch.settle.refund;

import java.util.List;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Transactional(propagation = Propagation.NEVER)
public class RefundBatchService {
    public record Result(int completed, int failed) {}
    private static final Logger log = LoggerFactory.getLogger(RefundBatchService.class);
    private final RefundBatchRepository repository;
    private final RefundBatchWorker worker;
    private final TransactionTemplate transaction;
    private final TransactionTemplate requiresNew;

    public RefundBatchService(RefundBatchRepository repository, RefundBatchWorker worker,
                              @Qualifier("transactionTemplate") TransactionTemplate transaction,
                              @Qualifier("requiresNewTx") TransactionTemplate requiresNew) {
        this.repository = repository; this.worker = worker; this.transaction = transaction; this.requiresNew = requiresNew;
    }

    public void runPending() {
        for (long projectId : repository.pendingProjects()) {
            try { run(projectId, false); }
            catch (RuntimeException e) { log.error("환불 배치 조정 실패: project={}", projectId, e); }
        }
    }

    public Result run(long projectId, boolean includeFailed) {
        repository.requireProject(projectId);
        return execute(projectId, repository.targets(projectId, includeFailed), includeFailed, false);
    }

    public Result retry(long refundId) {
        var target = repository.target(refundId).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        if (!target.fundingFailed() || "DONE".equals(target.status())) throw new BusinessException(SettleErrorCode.NOT_RETRYABLE);
        return execute(target.projectId(), List.of(refundId), true, true);
    }

    private Result execute(long projectId, List<Long> ids, boolean includeFailed, boolean rejectAlreadyDone) {
        if (ids.isEmpty()) return new Result(0, 0);
        long job = requiresNew.execute(s -> repository.startJob(projectId, ids.size()));
        int completed = 0, failed = 0;
        boolean alreadyDone = false;
        for (long refundId : ids) {
            try {
                var outcome = transaction.execute(s -> worker.process(refundId, includeFailed));
                if (outcome == RefundBatchWorker.Outcome.SKIPPED_FAILED) failed++;
                else {
                    completed++;
                    alreadyDone |= outcome == RefundBatchWorker.Outcome.ALREADY_DONE;
                }
            } catch (RuntimeException e) {
                failed++;
                log.error("환불 실행 실패: refund={}", refundId, e);
                // 업무 tx.execute가 롤백을 끝낸 다음에만 실패 상태를 새 트랜잭션에 기록한다.
                String message = e.getMessage() == null ? "환불 처리 중 오류가 발생했습니다." : e.getMessage();
                try { requiresNew.executeWithoutResult(s -> repository.fail(refundId, message)); }
                catch (RuntimeException recordingFailure) { log.error("환불 실패 기록도 실패: refund={}", refundId, recordingFailure); }
            }
        }
        Result result = new Result(completed, failed);
        requiresNew.executeWithoutResult(s -> repository.finishJob(job, result.completed(), result.failed()));
        if (rejectAlreadyDone && alreadyDone) throw new BusinessException(SettleErrorCode.NOT_RETRYABLE);
        return result;
    }
}
