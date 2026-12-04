package kr.ac.dankook.launch.pledge;

import java.util.Set;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.common.port.WalletService;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.common.web.PageResponse;
import kr.ac.dankook.launch.pledge.PledgeRepository.ProjectDetailRow;
import kr.ac.dankook.launch.pledge.PledgeViews.PledgePreview;
import kr.ac.dankook.launch.pledge.PledgeViews.Preview;
import kr.ac.dankook.launch.pledge.PledgeViews.ProjectCard;
import kr.ac.dankook.launch.pledge.PledgeViews.ProjectPublic;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** B-02 상세·미리보기, B-09 목록 (공개 조회). */
@Service
public class ProjectQueryService {
  static final Set<String> CATEGORIES = Set.of("DIGITAL", "PERFORMANCE", "PUBLICATION", "EVENT");
  private static final Set<String> PUBLIC_STATUSES =
      Set.of("APPROVED", "ONGOING", "SUCCEEDED", "FAILED", "RELEASED");
  private static final Set<String> JUDGED = Set.of("SUCCEEDED", "FAILED", "RELEASED");

  private final PledgeRepository repo;
  private final WalletService wallets;
  // A 의 구현이 머지되기 전에도 앱이 뜨도록 지연 조회한다 (비로그인 공개 조회는 사용하지 않음).
  private final ObjectProvider<TeamAuthorization> teamAuth;

  public ProjectQueryService(
      PledgeRepository repo, WalletService wallets, ObjectProvider<TeamAuthorization> teamAuth) {
    this.repo = repo;
    this.wallets = wallets;
    this.teamAuth = teamAuth;
  }

  public PageResponse<ProjectCard> list(String category, int page, int size) {
    String cat = (category == null || category.isBlank()) ? null : category.trim();
    if (cat != null && !CATEGORIES.contains(cat))
      throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    if (page < 0 || size < 1 || size > 100)
      throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    long total = repo.countOngoing(cat);
    return PageResponse.of(repo.findOngoing(cat, size, page * size), page, size, total);
  }

  public ProjectPublic detail(long projectId, LoginMember me) {
    ProjectDetailRow p = visible(projectId, me);
    boolean teamMember = me != null && isTeamMember(me, p.teamId());
    long raised =
        JUDGED.contains(p.status()) && p.confirmedAmount() != null
            ? p.confirmedAmount()
            : p.paidAmount();
    return new ProjectPublic(
        p.projectId(),
        p.name(),
        p.tagline(),
        p.category(),
        p.imageUrl(),
        p.videoUrl(),
        p.demoUrl(),
        p.problemDescription(),
        p.progressStage(),
        p.teamName(),
        p.status(),
        p.goalAmount(),
        raised,
        PledgeRepository.percent(raised, p.goalAmount()),
        p.supporterCount(),
        p.startAt(),
        p.endAt(),
        p.releaseDueDate(),
        p.releasedAt(),
        p.releaseUrl(),
        p.policy().name(),
        BenefitPreviews.views(repo.findBenefits(projectId)),
        p.open(),
        teamMember);
  }

  public Preview benefitPreview(long projectId, long amount, LoginMember me) {
    if (amount < 0) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    ProjectDetailRow p = visible(projectId, me);
    return BenefitPreviews.preview(p.policy(), amount, repo.findBenefits(projectId));
  }

  public PledgePreview pledgePreview(long projectId, long amount, LoginMember me) {
    if (amount < 1000) throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    ProjectDetailRow p = visible(projectId, me);
    Preview pv = BenefitPreviews.preview(p.policy(), amount, repo.findBenefits(projectId));
    long balance = wallets.balanceOf(wallets.memberWalletId(me.memberId()));
    return new PledgePreview(
        pv.amount(),
        pv.policy(),
        pv.cheerOnly(),
        pv.targetMinAmounts(),
        pv.benefits(),
        p.open(),
        balance,
        balance - amount,
        balance < amount);
  }

  /** 최신 미리보기 (BENEFIT_CHANGED details.preview 용). 트랜잭션 안에서 호출하면 최신 커밋 값을 읽는다. */
  Preview freshPreview(long projectId, BenefitPolicy policy, long amount) {
    return BenefitPreviews.preview(policy, amount, repo.findBenefits(projectId));
  }

  /** 공개 상태는 누구나, DRAFT·IN_REVIEW·REJECTED 는 해당 팀 ACTIVE 팀원·관리자만. 그 외 404 (B.3.3). */
  private ProjectDetailRow visible(long projectId, LoginMember me) {
    ProjectDetailRow p =
        repo.findProjectDetail(projectId)
            .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    if (PUBLIC_STATUSES.contains(p.status())) return p;
    if (me != null && (me.isAdmin() || isTeamMember(me, p.teamId()))) return p;
    throw new BusinessException(CommonErrorCode.NOT_FOUND);
  }

  private boolean isTeamMember(LoginMember me, long teamId) {
    return teamAuth.getObject().isActiveMember(me.memberId(), teamId);
  }
}
