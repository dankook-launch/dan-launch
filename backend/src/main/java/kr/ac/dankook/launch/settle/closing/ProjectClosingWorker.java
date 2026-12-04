package kr.ac.dankook.launch.settle.closing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import kr.ac.dankook.launch.common.port.WalletService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 한 프로젝트의 판정·대상 생성·성공 job 기록은 동일 트랜잭션이다. */
@Service
public class ProjectClosingWorker {
    private final ClosingRepository repository;
    private final WalletService wallets;

    public ProjectClosingWorker(ClosingRepository repository, WalletService wallets) {
        this.repository = repository;
        this.wallets = wallets;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void close(long projectId) {
        var candidate = repository.lockDueProject(projectId);
        if (candidate.isEmpty()) {
            return; // 다른 작업이 이미 처리했거나 아직 모집 중인 경우.
        }
        var project = candidate.get();
        long amount = repository.paidAmount(projectId);
        long balance = wallets.balanceOf(wallets.projectWalletId(projectId));
        if (balance != amount) {
            throw new IllegalStateException("보관 지갑 잔액과 유효 후원액이 다릅니다: project=" + projectId);
        }

        boolean succeeded = amount >= project.goalAmount();
        repository.judge(projectId, amount, succeeded);
        if (succeeded) {
            long fee = BigDecimal.valueOf(amount).multiply(project.feeRate())
                    .setScale(0, RoundingMode.FLOOR).longValueExact();
            repository.createSettlement(project, amount, fee);
        } else {
            repository.registerRefunds(projectId);
        }
        repository.recordSuccess(projectId);
    }
}
