package kr.ac.dankook.launch.pledge;

import java.util.Optional;
import kr.ac.dankook.launch.common.code.RefundReason;
import kr.ac.dankook.launch.common.code.RequestAction;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.common.port.IdempotencyService;
import kr.ac.dankook.launch.common.port.IdempotencyService.StoredResult;
import kr.ac.dankook.launch.common.port.RefundService;
import kr.ac.dankook.launch.pledge.PledgeRepository.GrantedSeat;
import kr.ac.dankook.launch.pledge.PledgeRepository.LockedPledge;
import kr.ac.dankook.launch.pledge.PledgeViews.CancelResult;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** B-07 후원 취소 (SIR-02). 잠금 순서 project → pledge → benefit → (refund) → wallet. 문장 순서는 B.3.5 그대로. */
@Service
public class CancelTxService {
  public record CancelCommand(long memberId, long pledgeId, String requestKey) {}

  private final PledgeRepository repo;
  private final IdempotencyService idempotency;
  // D 의 RefundService 는 임시 구현과 진짜 구현이 함께 있는 동안 앱 기동을 막지 않도록 지연 조회한다.
  private final ObjectProvider<RefundService> refunds;

  public CancelTxService(
      PledgeRepository repo, IdempotencyService idempotency, ObjectProvider<RefundService> refunds) {
    this.repo = repo;
    this.idempotency = idempotency;
    this.refunds = refunds;
  }

  @Transactional
  public CancelResult cancel(CancelCommand cmd) {
    // 0. 요청 키
    Optional<StoredResult> prev =
        idempotency.acquire(cmd.requestKey(), cmd.memberId(), RequestAction.CANCEL);
    if (prev.isPresent()) return replay(prev.get());

    // 1. 본인 후원
    long projectId =
        repo.findProjectOfMyPledge(cmd.pledgeId(), cmd.memberId())
            .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));

    // 2. 프로젝트 공유 잠금 + 모집 중 확인
    boolean open = repo.lockProjectForShare(projectId).map(p -> p.open()).orElse(false);
    if (!open) throw new BusinessException(PledgeErrorCode.PLEDGE_NOT_CANCELABLE);

    // 3. 후원 잠금 + PAID 확인
    LockedPledge pledge = repo.lockPledge(cmd.pledgeId());
    if (!"PAID".equals(pledge.status()))
      throw new BusinessException(PledgeErrorCode.PLEDGE_NOT_CANCELABLE);

    // 4. 정원 있는 그룹 자리 복구 (min_amount 오름차순 잠금)
    for (GrantedSeat seat : repo.lockGrantedBenefits(cmd.pledgeId())) {
      if (seat.capacity() != null) repo.releaseSeat(projectId, seat.minAmount());
    }
    repo.cancelPledgeBenefits(cmd.pledgeId());

    // 5. 보관 지갑 → 내 지갑 즉시 환불 (D)
    long paymentId = repo.findPaymentIdOfPledge(cmd.pledgeId());
    long refundId = refunds.getObject().refundImmediately(paymentId, RefundReason.CANCEL);

    // 6. 후원 취소
    repo.markPledgeCanceled(cmd.pledgeId());

    // 7. 요청 키 완료
    idempotency.succeed(cmd.requestKey(), "REFUND", refundId);
    return new CancelResult(cmd.pledgeId(), refundId, pledge.amount(), false);
  }

  private CancelResult replay(StoredResult stored) {
    if (!stored.succeeded() || stored.resultId() == null)
      throw StoredErrors.replay(stored.resultType());
    long refundId = stored.resultId();
    long[] r =
        repo.findCancelResultByRefund(refundId)
            .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    return new CancelResult(r[0], refundId, r[1], true);
  }
}
