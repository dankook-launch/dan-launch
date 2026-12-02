package kr.ac.dankook.launch.settle;

import org.springframework.stereotype.Component;

/** 기본 실행은 실패를 인위적으로 만들지 않는다. 대체 Bean은 테스트/demo에서 Primary로 선택한다. */
@Component
public class NoFaultInjector implements FaultInjector {
    @Override
    public void beforeRefund(long refundId, long paymentId) {
        // 기본 실행: 고장 주입 없음.
    }

    @Override
    public void beforePayout(long settlementId) {
        // 기본 실행: 고장 주입 없음.
    }
}
