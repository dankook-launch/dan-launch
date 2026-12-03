package kr.ac.dankook.launch.pledge;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.pledge.PledgeViews.BenefitsRequest;
import kr.ac.dankook.launch.pledge.PledgeViews.ManagedBenefits;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/manage/projects/{projectId:[0-9]+}/benefits")
@Tag(name = "B 혜택 그룹 관리")
public class BenefitManageController {
  private final BenefitEditService service;

  public BenefitManageController(BenefitEditService service) {
    this.service = service;
  }

  @GetMapping
  @Operation(summary = "[B-01] 혜택 그룹 조회 (팀원)")
  public ManagedBenefits get(@PathVariable long projectId, @AuthenticationPrincipal LoginMember me) {
    return service.get(me.memberId(), projectId);
  }

  @PutMapping
  @Operation(summary = "[B-01] 혜택 그룹 전체 저장 (DRAFT 만)")
  public ManagedBenefits put(
      @PathVariable long projectId,
      @Valid @RequestBody BenefitsRequest body,
      @AuthenticationPrincipal LoginMember me) {
    return service.replace(me.memberId(), projectId, body.benefits());
  }
}
