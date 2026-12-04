package kr.ac.dankook.launch.settle.closing;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class ClosingScheduler {
    private final ClosingService closing;

    public ClosingScheduler(ClosingService closing) {
        this.closing = closing;
    }

    @Scheduled(fixedDelayString = "${app.scheduler.delay-ms}")
    public void tick() {
        closing.closeDueProjects();
        // Phase 2에서 실제 refundBatchService.runPending/settlementService.payPending을 연결한다.
        // 지금은 PENDING 대상 생성까지만 처리하며 가짜 지급 성공을 만들지 않는다.
    }
}
