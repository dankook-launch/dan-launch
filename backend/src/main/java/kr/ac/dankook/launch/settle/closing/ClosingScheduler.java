package kr.ac.dankook.launch.settle.closing;

import kr.ac.dankook.launch.settle.refund.RefundBatchService;
import kr.ac.dankook.launch.settle.settlement.SettlementService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class ClosingScheduler {
    private final ClosingService closing;
    private final RefundBatchService refunds;
    private final SettlementService settlements;

    public ClosingScheduler(ClosingService closing, RefundBatchService refunds, SettlementService settlements) {
        this.closing = closing;
        this.refunds = refunds;
        this.settlements = settlements;
    }

    @Scheduled(fixedDelayString = "${app.scheduler.delay-ms}")
    public void tick() {
        closing.closeDueProjects();
        refunds.runPending();
        settlements.payPending();
    }
}
