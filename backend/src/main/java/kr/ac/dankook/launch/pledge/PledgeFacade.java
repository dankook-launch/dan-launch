package kr.ac.dankook.launch.pledge;

import java.util.HashMap;
import java.util.Map;
import kr.ac.dankook.launch.common.code.RequestAction;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.port.IdempotencyService;
import kr.ac.dankook.launch.common.port.WalletService;
import kr.ac.dankook.launch.pledge.PledgeTxService.PledgeCommand;
import kr.ac.dankook.launch.pledge.PledgeViews.PledgeResult;
import org.springframework.stereotype.Service;

/** 트랜잭션 없음. 업무 트랜잭션이 업무 오류로 롤백되면 요청 키에 실패를 별도 트랜잭션으로 기록한다 (공통 7.5). */
@Service
public class PledgeFacade {
  private final PledgeTxService tx;
  private final IdempotencyService idempotency;
  private final WalletService wallets;

  public PledgeFacade(PledgeTxService tx, IdempotencyService idempotency, WalletService wallets) {
    this.tx = tx;
    this.idempotency = idempotency;
    this.wallets = wallets;
  }

  public PledgeResult pledge(PledgeCommand cmd) {
    try {
      return tx.pledge(cmd);
    } catch (BusinessException e) {
      if (StoredErrors.shouldRecord(e))
        StoredErrors.recordQuietly(
            () ->
                idempotency.recordFailure(
                    cmd.requestKey(), cmd.memberId(), RequestAction.PLEDGE, e.code().name()));
      // C 는 INSUFFICIENT_BALANCE 에 잔액을 넣지 않으므로 여기서 채운다 (B.3.4)
      if ("INSUFFICIENT_BALANCE".equals(e.code().name()) && !e.details().containsKey("balance")) {
        Map<String, Object> details = new HashMap<>(e.details());
        details.put("balance", wallets.balanceOf(wallets.memberWalletId(cmd.memberId())));
        throw new BusinessException(e.code(), details);
      }
      throw e;
    }
  }
}
