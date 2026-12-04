package kr.ac.dankook.launch.settle.closing;

import kr.ac.dankook.launch.settle.refund.RefundBatchService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class ClosingScheduler {
    private final ClosingService closing;
    private final RefundBatchService refunds;

    public ClosingScheduler(ClosingService closing, RefundBatchService refunds) {
        this.closing = closing;
        this.refunds = refunds;
    }

    @Scheduled(fixedDelayString = "${app.scheduler.delay-ms}")
    public void tick() {
        closing.closeDueProjects();
        refunds.runPending();
        // 정산 지급은 A의 지급 시점 대표 확인 연동과 함께 후속 작업에서 연결한다.
    }
}
