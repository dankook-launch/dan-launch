package kr.ac.dankook.launch.pledge;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import kr.ac.dankook.launch.common.code.PaymentType;
import kr.ac.dankook.launch.common.code.RequestAction;
import kr.ac.dankook.launch.common.code.TransferType;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.common.port.IdempotencyService;
import kr.ac.dankook.launch.common.port.IdempotencyService.StoredResult;
import kr.ac.dankook.launch.common.port.LedgerService;
import kr.ac.dankook.launch.common.port.PaymentService;
import kr.ac.dankook.launch.common.port.TransferCause;
import kr.ac.dankook.launch.common.port.WalletService;
import kr.ac.dankook.launch.pledge.PledgeRepository.OpenCheck;
import kr.ac.dankook.launch.pledge.PledgeRepository.PledgeHead;
import kr.ac.dankook.launch.pledge.PledgeViews.PledgeResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** B-03~B-06 후원 확정. 문장 순서는 B.3.4 그대로 (리뷰어가 대조). */
@Service
public class PledgeTxService {
  public record PledgeCommand(
      long memberId,
      long projectId,
      long amount,
      List<Long> expectedMinAmounts,
      String requestKey) {}

  private final PledgeRepository repo;
  private final ProjectQueryService queries;
  private final IdempotencyService idempotency;
  private final PaymentService payments;
  private final LedgerService ledger;
  private final WalletService wallets;

  public PledgeTxService(
      PledgeRepository repo,
      ProjectQueryService queries,
      IdempotencyService idempotency,
      PaymentService payments,
      LedgerService ledger,
      WalletService wallets) {
    this.repo = repo;
    this.queries = queries;
    this.idempotency = idempotency;
    this.payments = payments;
    this.ledger = ledger;
    this.wallets = wallets;
  }

  @Transactional
  public PledgeResult pledge(PledgeCommand cmd) {
    // 0. 요청 키 선점 → 이미 처리된 키면 기존 결과
    Optional<StoredResult> prev =
        idempotency.acquire(cmd.requestKey(), cmd.memberId(), RequestAction.PLEDGE);
    if (prev.isPresent()) return replay(prev.get(), cmd.memberId());

    // 1. 프로젝트 공유 잠금 + 모집 상태 재확인 (마감과의 순서 보장)
    OpenCheck project =
        repo.lockProjectForShare(cmd.projectId())
            .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    if (!project.open()) throw new BusinessException(PledgeErrorCode.PROJECT_NOT_OPEN);

    // 2. 금액 검사
    if (cmd.amount() < 1000) throw new BusinessException(CommonErrorCode.INVALID_INPUT);

    // 3. 자격 혜택 그룹을 min_amount 오름차순 배타 잠금
    List<BenefitRow> locked = repo.lockEligibleBenefits(cmd.projectId(), cmd.amount());

    // 4. 서버 계산 vs 사용자가 확인한 목록 — 다르면 전체 롤백 후 재확인 (BR-20)
    List<Long> target = BenefitCalculator.target(project.policy(), cmd.amount(), locked);
    if (!new HashSet<>(target).equals(new HashSet<>(cmd.expectedMinAmounts())))
      throw benefitChanged(cmd, project);

    // 5. 정원 있는 그룹마다 오름차순으로 자리 확보 (조건부 UPDATE)
    for (BenefitRow row : locked) {
      if (row.capacity() == null || !target.contains(row.minAmount())) continue;
      if (!repo.takeSeat(cmd.projectId(), row.minAmount())) throw benefitChanged(cmd, project);
    }

    // 6~7. 후원·혜택 부여
    long pledgeId = repo.insertPledge(cmd.memberId(), cmd.projectId(), cmd.amount());
    repo.insertPledgeBenefits(pledgeId, cmd.projectId(), target);

    // 8~9. 결제 기록 → 회원 지갑에서 보관 지갑으로 (잔액 부족이면 INSUFFICIENT_BALANCE 로 전체 롤백)
    long paymentId =
        payments.create(cmd.memberId(), PaymentType.PLEDGE, cmd.amount(), null, pledgeId);
    ledger.move(
        TransferType.PLEDGE,
        wallets.memberWalletId(cmd.memberId()),
        wallets.projectWalletId(cmd.projectId()),
        cmd.amount(),
        TransferCause.payment(paymentId));

    // 10. 요청 키 완료
    idempotency.succeed(cmd.requestKey(), "PLEDGE", pledgeId);
    return load(pledgeId, cmd.memberId(), false);
  }

  /** GET /api/pledges/{id} 와 replay 응답. balanceAfter 는 현재 잔액. */
  @Transactional(readOnly = true)
  public PledgeResult find(long pledgeId, long memberId) {
    return load(pledgeId, memberId, false);
  }

  private PledgeResult replay(StoredResult stored, long memberId) {
    if (!stored.succeeded() || stored.resultId() == null)
      throw StoredErrors.replay(stored.resultType());
    return load(stored.resultId(), memberId, true);
  }

  private PledgeResult load(long pledgeId, long memberId, boolean replay) {
    PledgeHead h =
        repo.findMyPledgeHead(pledgeId, memberId)
            .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    long balance = wallets.balanceOf(wallets.memberWalletId(memberId));
    return new PledgeResult(
        h.pledgeId(),
        h.projectId(),
        h.projectName(),
        h.amount(),
        h.amount(),
        balance,
        h.pledgedAt(),
        repo.findGrantedBenefits(pledgeId),
        replay);
  }

  private BusinessException benefitChanged(PledgeCommand cmd, OpenCheck project) {
    return new BusinessException(
        PledgeErrorCode.BENEFIT_CHANGED,
        Map.of(
            "preview", queries.freshPreview(cmd.projectId(), project.policy(), cmd.amount())));
  }
}
