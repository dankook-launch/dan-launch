package kr.ac.dankook.launch.settle.settlement;

import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.settle.SettleErrorCode;
import org.slf4j.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Transactional(propagation=Propagation.NEVER)
public class SettlementService {
    private static final Logger log=LoggerFactory.getLogger(SettlementService.class);
    private final SettlementRepository repository;
    private final SettlementWorker worker;
    private final ObjectProvider<TeamAuthorization> teams;
    private final TransactionTemplate tx;
    private final TransactionTemplate requiresNew;
    public SettlementService(SettlementRepository repository, SettlementWorker worker, ObjectProvider<TeamAuthorization> teams,
            @Qualifier("transactionTemplate") TransactionTemplate tx, @Qualifier("requiresNewTx") TransactionTemplate requiresNew) {
        this.repository=repository; this.worker=worker; this.teams=teams; this.tx=tx; this.requiresNew=requiresNew;
    }
    public void payPending() {
        // A 포트가 없는 중간 개발 상태에서도 환불/마감은 동작하며 지급 대상은 보존한다.
        if (teams.getIfAvailable()==null) { log.warn("정산 지급 대기: TeamAuthorization 구현이 필요합니다."); return; }
        for (long id: repository.pending()) {
            try { execute(repository.target(id),false,false); }
            catch (RuntimeException e) { log.error("정산 배치 조정 실패: settlement={}",id,e); }
        }
    }
    public SettlementRepository.Result retry(long id) {
        var target=repository.target(id);
        if ("PAID".equals(target.status())) throw new BusinessException(SettleErrorCode.NOT_RETRYABLE);
        if (teams.getIfAvailable()==null) throw new BusinessException(CommonErrorCode.BUSY);
        return execute(target,true,true);
    }
    private SettlementRepository.Result execute(SettlementRepository.Target target, boolean includeFailed, boolean rejectPaid) {
        long job=requiresNew.execute(s -> repository.startJob(target.projectId()));
        boolean success=false, alreadyPaid=false;
        try {
            var outcome=tx.execute(s -> worker.pay(target.id(),includeFailed));
            success=outcome!=SettlementWorker.Outcome.SKIPPED_FAILED;
            alreadyPaid=outcome==SettlementWorker.Outcome.ALREADY_PAID;
        } catch (RuntimeException e) {
            log.error("정산 지급 실패: settlement={}",target.id(),e);
            String message=e.getMessage()==null?"정산 처리 중 오류가 발생했습니다.":e.getMessage();
            try { requiresNew.executeWithoutResult(s -> repository.fail(target.id(),message)); }
            catch (RuntimeException recordingFailure) { log.error("정산 실패 기록도 실패: settlement={}",target.id(),recordingFailure); }
        }
        boolean completed=success;
        requiresNew.executeWithoutResult(s -> repository.finishJob(job,completed));
        if (rejectPaid && alreadyPaid) throw new BusinessException(SettleErrorCode.NOT_RETRYABLE);
        return repository.result(target.id());
    }
}
