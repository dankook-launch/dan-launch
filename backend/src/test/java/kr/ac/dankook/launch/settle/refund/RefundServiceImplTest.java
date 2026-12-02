package kr.ac.dankook.launch.settle.refund;

import java.util.Optional;
import kr.ac.dankook.launch.common.code.PaymentType;
import kr.ac.dankook.launch.common.code.RefundReason;
import kr.ac.dankook.launch.common.code.TransferType;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.common.error.Constraints;
import kr.ac.dankook.launch.common.port.LedgerService;
import kr.ac.dankook.launch.common.port.TransferCause;
import kr.ac.dankook.launch.common.port.WalletService;
import kr.ac.dankook.launch.settle.FaultInjector;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 호출 계약 단위 검증. DB 롤백·Spring 프록시·동시성은 별도 통합 테스트가 필요하다. */
@ExtendWith(MockitoExtension.class)
class RefundServiceImplTest {
    @Mock RefundRepository refunds;
    @Mock WalletService wallets;
    @Mock LedgerService ledger;
    @Mock FaultInjector faults;
    private RefundServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new RefundServiceImpl(refunds, wallets, ledger, faults);
    }

    @Test
    void registrationFeeReturnsToOriginalPayer() {
        RefundPayment payment = new RefundPayment(11, 7, PaymentType.REG_FEE, 10_000, 30L, null);
        when(refunds.findPayment(11)).thenReturn(Optional.of(payment));
        when(refunds.insertPending(payment, RefundReason.REVIEW_REJECTED)).thenReturn(91L);
        when(wallets.platformWalletId()).thenReturn(1L);
        when(wallets.memberWalletId(7)).thenReturn(20L);

        assertEquals(91, service.refundImmediately(11, RefundReason.REVIEW_REJECTED));

        var order = inOrder(refunds, faults, ledger);
        order.verify(refunds).insertPending(payment, RefundReason.REVIEW_REJECTED);
        order.verify(faults).beforeRefund(91, 11);
        order.verify(ledger).move(TransferType.REFUND, 1L, 20, 10_000, TransferCause.refund(91));
        order.verify(refunds).markImmediateDone(91);
        verify(wallets, never()).projectWalletId(anyLong());
    }

    @Test
    void cancellationUsesProjectResolvedThroughPledge() {
        RefundPayment payment = new RefundPayment(12, 8, PaymentType.PLEDGE, 25_000, 31L, 50L);
        when(refunds.findPayment(12)).thenReturn(Optional.of(payment));
        when(refunds.insertPending(payment, RefundReason.CANCEL)).thenReturn(92L);
        when(wallets.projectWalletId(31)).thenReturn(100L);
        when(wallets.memberWalletId(8)).thenReturn(21L);

        assertEquals(92, service.refundImmediately(12, RefundReason.CANCEL));

        verify(ledger).move(TransferType.REFUND, 100L, 21, 25_000, TransferCause.refund(92));
        verify(refunds).markImmediateDone(92);
        verify(wallets, never()).platformWalletId();
    }

    @Test
    void mismatchedReasonAndChargePaymentAreRejectedBeforeWriting() {
        when(refunds.findPayment(11)).thenReturn(Optional.of(
                new RefundPayment(11, 7, PaymentType.REG_FEE, 10_000, 30L, null)));
        when(refunds.findPayment(12)).thenReturn(Optional.of(
                new RefundPayment(12, 7, PaymentType.CHARGE, 10_000, null, null)));

        for (long id : new long[] {11, 12}) {
            BusinessException error = assertThrows(BusinessException.class,
                    () -> service.refundImmediately(id, RefundReason.CANCEL));
            assertEquals(CommonErrorCode.INVALID_INPUT, error.code());
        }
        verify(refunds, never()).insertPending(any(), any());
        verifyNoInteractions(wallets, ledger, faults);
    }

    @Test
    void missingPaymentIsNotFound() {
        when(refunds.findPayment(404)).thenReturn(Optional.empty());
        BusinessException error = assertThrows(BusinessException.class,
                () -> service.refundImmediately(404, RefundReason.CANCEL));
        assertEquals(CommonErrorCode.NOT_FOUND, error.code());
        verifyNoInteractions(wallets, ledger, faults);
    }

    @Test
    void invalidArgumentsDoNotTouchDatabase() {
        assertThrows(BusinessException.class, () -> service.refundImmediately(0, RefundReason.CANCEL));
        assertThrows(BusinessException.class, () -> service.refundImmediately(11, null));
        verifyNoInteractions(refunds, wallets, ledger, faults);
    }

    @Test
    void missingProjectRelationIsRejectedBeforeWriting() {
        when(refunds.findPayment(12)).thenReturn(Optional.of(
                new RefundPayment(12, 8, PaymentType.PLEDGE, 25_000, null, 50L)));
        BusinessException error = assertThrows(BusinessException.class,
                () -> service.refundImmediately(12, RefundReason.CANCEL));
        assertEquals(CommonErrorCode.INVALID_STATE, error.code());
        verify(refunds, never()).insertPending(any(), any());
        verifyNoInteractions(wallets, ledger, faults);
    }

    @Test
    void duplicateRefundConstraintBecomesBusinessError() {
        RefundPayment payment = new RefundPayment(11, 7, PaymentType.REG_FEE, 10_000, 30L, null);
        var duplicate = new DataIntegrityViolationException("duplicate refund");
        when(refunds.findPayment(11)).thenReturn(Optional.of(payment));
        when(refunds.insertPending(payment, RefundReason.REVIEW_REJECTED)).thenThrow(duplicate);
        try (MockedStatic<Constraints> constraints = mockStatic(Constraints.class)) {
            constraints.when(() -> Constraints.violated(duplicate, "uq_refund_payment")).thenReturn(true);
            BusinessException error = assertThrows(BusinessException.class,
                    () -> service.refundImmediately(11, RefundReason.REVIEW_REJECTED));
            assertEquals(SettleErrorCode.ALREADY_REFUNDED, error.code());
        }
        verifyNoInteractions(wallets, ledger, faults);
    }

    @Test
    void unrelatedDatabaseConstraintIsNotMisreportedAsDuplicate() {
        RefundPayment payment = new RefundPayment(11, 7, PaymentType.REG_FEE, 10_000, 30L, null);
        var failure = new DataIntegrityViolationException("different constraint");
        when(refunds.findPayment(11)).thenReturn(Optional.of(payment));
        when(refunds.insertPending(payment, RefundReason.REVIEW_REJECTED)).thenThrow(failure);
        try (MockedStatic<Constraints> constraints = mockStatic(Constraints.class)) {
            constraints.when(() -> Constraints.violated(failure, "uq_refund_payment")).thenReturn(false);
            assertSame(failure, assertThrows(DataIntegrityViolationException.class,
                    () -> service.refundImmediately(11, RefundReason.REVIEW_REJECTED)));
        }
        verifyNoInteractions(wallets, ledger, faults);
    }

    @Test
    void ledgerFailurePropagatesWithoutMarkingDone() {
        RefundPayment payment = new RefundPayment(11, 7, PaymentType.REG_FEE, 10_000, 30L, null);
        when(refunds.findPayment(11)).thenReturn(Optional.of(payment));
        when(refunds.insertPending(payment, RefundReason.REVIEW_REJECTED)).thenReturn(91L);
        when(wallets.platformWalletId()).thenReturn(1L);
        when(wallets.memberWalletId(7)).thenReturn(20L);
        var failure = new IllegalStateException("ledger unavailable");
        when(ledger.move(TransferType.REFUND, 1L, 20, 10_000, TransferCause.refund(91))).thenThrow(failure);

        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> service.refundImmediately(11, RefundReason.REVIEW_REJECTED)));
        verify(refunds, never()).markImmediateDone(anyLong());
    }

    @Test
    void faultInjectionStopsBeforeMoneyMoves() {
        RefundPayment payment = new RefundPayment(11, 7, PaymentType.REG_FEE, 10_000, 30L, null);
        when(refunds.findPayment(11)).thenReturn(Optional.of(payment));
        when(refunds.insertPending(payment, RefundReason.REVIEW_REJECTED)).thenReturn(91L);
        when(wallets.platformWalletId()).thenReturn(1L);
        when(wallets.memberWalletId(7)).thenReturn(20L);
        doThrow(new IllegalStateException("injected failure")).when(faults).beforeRefund(91, 11);

        assertThrows(IllegalStateException.class,
                () -> service.refundImmediately(11, RefundReason.REVIEW_REJECTED));
        verifyNoInteractions(ledger);
        verify(refunds, never()).markImmediateDone(anyLong());
    }
}
