package kr.ac.dankook.launch.settle.refund;

import kr.ac.dankook.launch.common.code.PaymentType;
import kr.ac.dankook.launch.common.code.RefundReason;
import kr.ac.dankook.launch.common.code.TransferType;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.common.error.Constraints;
import kr.ac.dankook.launch.common.port.LedgerService;
import kr.ac.dankook.launch.common.port.RefundService;
import kr.ac.dankook.launch.common.port.TransferCause;
import kr.ac.dankook.launch.common.port.WalletService;
import kr.ac.dankook.launch.settle.FaultInjector;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공통 6.3 포트를 구현한다. 잔액 변경은 C의 LedgerService에 위임한다.
 * 호출자는 권한·상태 검사와 project/review/pledge/benefit 선행 잠금을 수행해야 한다.
 * 새 환불만 생성하며, 이미 등록된 PENDING/FAILED 환불 재실행은 배치의 별도 경로다.
 */
@Service
public class RefundServiceImpl implements RefundService {
    private final RefundRepository refunds;
    private final WalletService wallets;
    private final LedgerService ledger;
    private final FaultInjector faults;

    public RefundServiceImpl(RefundRepository refunds, WalletService wallets,
                             LedgerService ledger, FaultInjector faults) {
        this.refunds = refunds;
        this.wallets = wallets;
        this.ledger = ledger;
        this.faults = faults;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public long refundImmediately(long paymentId, RefundReason reason) {
        if (paymentId <= 0 || reason == null) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        }
        RefundPayment payment = refunds.findPayment(paymentId)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
        validate(payment, reason);

        long refundId;
        try {
            refundId = refunds.insertPending(payment, reason);
        } catch (DataIntegrityViolationException e) {
            if (Constraints.violated(e, "uq_refund_payment")) {
                // PostgreSQL 오류 발생 후 같은 트랜잭션에서 계속 SQL을 실행하지 않는다.
                throw new BusinessException(SettleErrorCode.ALREADY_REFUNDED);
            }
            throw e;
        }

        long fromWalletId = payment.type() == PaymentType.REG_FEE
                ? wallets.platformWalletId()
                : wallets.projectWalletId(payment.projectIdResolved());
        long toWalletId = wallets.memberWalletId(payment.memberId());
        faults.beforeRefund(refundId, paymentId);
        ledger.move(TransferType.REFUND, fromWalletId, toWalletId, payment.amount(),
                TransferCause.refund(refundId));
        refunds.markImmediateDone(refundId);
        // B가 CANCELED를, 목표 미달 배치가 REFUNDED를 같은 업무 트랜잭션에서 기록한다.
        return refundId;
    }

    private static void validate(RefundPayment payment, RefundReason reason) {
        PaymentType expected = switch (reason) {
            case REVIEW_REJECTED -> PaymentType.REG_FEE;
            case CANCEL, FUNDING_FAILED -> PaymentType.PLEDGE;
        };
        if (payment.type() != expected) {
            throw new BusinessException(CommonErrorCode.INVALID_INPUT);
        }
        if (payment.amount() <= 0 || payment.projectIdResolved() == null
                || (payment.type() == PaymentType.PLEDGE && payment.pledgeId() == null)) {
            throw new BusinessException(CommonErrorCode.INVALID_STATE);
        }
    }
}
