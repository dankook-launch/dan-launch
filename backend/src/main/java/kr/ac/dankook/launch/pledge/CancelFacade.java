package kr.ac.dankook.launch.pledge;

import kr.ac.dankook.launch.common.code.RequestAction;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.port.IdempotencyService;
import kr.ac.dankook.launch.pledge.CancelTxService.CancelCommand;
import kr.ac.dankook.launch.pledge.PledgeViews.CancelResult;
import org.springframework.stereotype.Service;

/** 트랜잭션 없음 (공통 7.5). */
@Service
public class CancelFacade {
  private final CancelTxService tx;
  private final IdempotencyService idempotency;

  public CancelFacade(CancelTxService tx, IdempotencyService idempotency) {
    this.tx = tx;
    this.idempotency = idempotency;
  }

  public CancelResult cancel(CancelCommand cmd) {
    try {
      return tx.cancel(cmd);
    } catch (BusinessException e) {
      if (StoredErrors.shouldRecord(e))
        StoredErrors.recordQuietly(
            () ->
                idempotency.recordFailure(
                    cmd.requestKey(), cmd.memberId(), RequestAction.CANCEL, e.code().name()));
      throw e;
    }
  }
}
