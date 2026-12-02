package kr.ac.dankook.launch.settle;

/** D.2: 테스트·demo에서 금전 이동 직전 실패를 주입하는 경계. */
public interface FaultInjector {
    void beforeRefund(long refundId, long paymentId);

    void beforePayout(long settlementId);
}
