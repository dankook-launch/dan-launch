package kr.ac.dankook.launch.pledge;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.common.error.Constraints;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.pledge.PledgeRepository.ProjectHeader;
import kr.ac.dankook.launch.pledge.PledgeViews.BenefitInput;
import kr.ac.dankook.launch.pledge.PledgeViews.ManagedBenefit;
import kr.ac.dankook.launch.pledge.PledgeViews.ManagedBenefits;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** B-01 혜택 그룹 등록·수정. 권한 requireProjectMember, DRAFT 일 때만 (BR-18). */
@Service
public class BenefitEditService {
  static final int MAX_ROWS = 10;
  private static final String DUPLICATED = "같은 최소 금액의 혜택 그룹이 있습니다.";

  private final PledgeRepository repo;
  private final ObjectProvider<TeamAuthorization> teamAuth;

  public BenefitEditService(PledgeRepository repo, ObjectProvider<TeamAuthorization> teamAuth) {
    this.repo = repo;
    this.teamAuth = teamAuth;
  }

  @Transactional(readOnly = true)
  public ManagedBenefits get(long memberId, long projectId) {
    teamAuth.getObject().requireProjectMember(memberId, projectId);
    ProjectHeader h =
        repo.findProjectHeader(projectId)
            .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    return view(projectId, h.policy(), "DRAFT".equals(h.status()));
  }

  @Transactional
  public ManagedBenefits replace(long memberId, long projectId, List<BenefitInput> inputs) {
    validate(inputs);
    teamAuth.getObject().requireProjectMember(memberId, projectId);
    String status =
        repo.lockProjectStatus(projectId)
            .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
    if (!"DRAFT".equals(status)) throw new BusinessException(CommonErrorCode.INVALID_STATE);
    try {
      repo.replaceBenefits(projectId, inputs);
    } catch (DataIntegrityViolationException e) {
      if (Constraints.violated(e, "pk_benefit"))
        throw new BusinessException(CommonErrorCode.INVALID_INPUT, Map.of("reason", DUPLICATED));
      throw e;
    }
    ProjectHeader h = repo.findProjectHeader(projectId).orElseThrow();
    return view(projectId, h.policy(), true);
  }

  /** 서버 최종 검증 (BR-05·08): 최대 10행, 최소 금액 중복 금지. 필드 단위 검증은 요청 DTO 의 Bean Validation. */
  static void validate(List<BenefitInput> inputs) {
    if (inputs == null || inputs.size() > MAX_ROWS)
      throw new BusinessException(CommonErrorCode.INVALID_INPUT);
    Set<Long> seen = new HashSet<>();
    for (BenefitInput b : inputs) {
      if (b == null
          || b.minAmount() == null
          || b.minAmount() < 1000
          || b.name() == null
          || b.name().isBlank()
          || b.name().trim().length() > 50
          || b.description() == null
          || b.description().isBlank()
          || b.description().trim().length() > 1000
          || (b.capacity() != null && b.capacity() < 1))
        throw new BusinessException(CommonErrorCode.INVALID_INPUT);
      if (!seen.add(b.minAmount()))
        throw new BusinessException(CommonErrorCode.INVALID_INPUT, Map.of("reason", DUPLICATED));
    }
  }

  private ManagedBenefits view(long projectId, BenefitPolicy policy, boolean editable) {
    List<ManagedBenefit> rows =
        repo.findBenefits(projectId).stream()
            .map(
                r ->
                    new ManagedBenefit(
                        r.minAmount(), r.name(), r.description(), r.capacity(), r.remaining()))
            .toList();
    return new ManagedBenefits(policy.name(), editable, rows);
  }
}
