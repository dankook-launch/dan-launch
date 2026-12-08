package kr.ac.dankook.launch.settle.closing;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ClosingService {
    private static final Logger log = LoggerFactory.getLogger(ClosingService.class);
    private final ClosingRepository repository;
    private final ProjectClosingWorker worker;
    private final TransactionTemplate transaction;
    private final TransactionTemplate requiresNew;

    public ClosingService(ClosingRepository repository, ProjectClosingWorker worker,
                          @Qualifier("transactionTemplate") TransactionTemplate transaction,
                          @Qualifier("requiresNewTx") TransactionTemplate requiresNew) {
        this.repository = repository;
        this.worker = worker;
        this.transaction = transaction;
        this.requiresNew = requiresNew;
    }

    /** 외부 트랜잭션에 합류하면 건별 격리가 깨지므로 배치 조정자는 트랜잭션 밖에서 실행한다. */
    @Transactional(propagation = Propagation.NEVER)
    public void closeDueProjects() {
        for (long projectId : repository.findDueProjects()) {
            try {
                transaction.executeWithoutResult(status -> worker.close(projectId));
            } catch (RuntimeException failure) {
                // execute가 예외를 반환한 시점에는 업무 트랜잭션 롤백이 끝났다.
                log.error("프로젝트 마감 실패: project={}", projectId, failure);
                try {
                    requiresNew.executeWithoutResult(status -> repository.recordFailure(projectId));
                } catch (RuntimeException recordingFailure) {
                    log.error("마감 실패 job 기록도 실패: project={}", projectId, recordingFailure);
                }
                // 다른 프로젝트는 계속 처리. 실패 프로젝트는 ONGOING이므로 다음 주기에 재시도.
            }
        }
    }
}
