package kr.ac.dankook.launch.settle.refund;

import kr.ac.dankook.launch.common.code.TransferType;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.common.port.*;
import kr.ac.dankook.launch.settle.FaultInjector;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class RefundBatchWorker {
    enum Outcome { COMPLETED, ALREADY_DONE, SKIPPED_FAILED }
    private final RefundBatchRepository repository;
    private final WalletService wallets;
    private final LedgerService ledger;
    private final FaultInjector faults;

    public RefundBatchWorker(RefundBatchRepository repository, WalletService wallets, LedgerService ledger, FaultInjector faults) {
        this.repository = repository; this.wallets = wallets; this.ledger = ledger; this.faults = faults;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Outcome process(long refundId, boolean includeFailed) {
        var target = repository.target(refundId).orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        if (!target.fundingFailed()) throw new BusinessException(SettleErrorCode.NOT_RETRYABLE);
        // 전역 순서 pledge → refund → wallet(C). 같은 환불 실행자가 먼저 커밋하면 여기서 재확인한다.
        String pledgeStatus = repository.lockPledge(target.pledgeId());
        String status = repository.lockRefund(refundId);
        if ("DONE".equals(status)) return Outcome.ALREADY_DONE;
        if ("FAILED".equals(status) && !includeFailed) return Outcome.SKIPPED_FAILED;
        if (!"PAID".equals(pledgeStatus) || target.amount() <= 0 || target.amount() != target.paidAmount()
                || target.amount() != target.pledgedAmount() || target.memberId() != target.pledgeMember())
            throw new BusinessException(CommonErrorCode.INVALID_STATE);
        faults.beforeRefund(refundId, target.paymentId());
        ledger.move(TransferType.REFUND, wallets.projectWalletId(target.projectId()),
                wallets.memberWalletId(target.memberId()), target.amount(), TransferCause.refund(refundId));
        repository.complete(target);
        return Outcome.COMPLETED;
    }
}
