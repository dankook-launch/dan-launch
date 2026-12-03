package kr.ac.dankook.launch.pledge;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.common.web.PageResponse;
import kr.ac.dankook.launch.pledge.PledgeViews.Preview;
import kr.ac.dankook.launch.pledge.PledgeViews.ProjectCard;
import kr.ac.dankook.launch.pledge.PledgeViews.ProjectPublic;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 공개 조회 (로그인 불필요). me 는 비로그인이면 null. */
@RestController
@RequestMapping("/api/projects")
@Tag(name = "B 프로젝트 탐색")
public class ProjectPublicController {
  private final ProjectQueryService queries;

  public ProjectPublicController(ProjectQueryService queries) {
    this.queries = queries;
  }

  @GetMapping
  @Operation(summary = "[B-09] 진행 중 프로젝트 목록 (마감 임박순)")
  public PageResponse<ProjectCard> list(
      @RequestParam(required = false) String category,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "12") int size) {
    return queries.list(category, page, size);
  }

  @GetMapping("/{projectId:[0-9]+}")
  @Operation(summary = "[B-02] 프로젝트 상세")
  public ProjectPublic detail(
      @PathVariable long projectId, @AuthenticationPrincipal LoginMember me) {
    return queries.detail(projectId, me);
  }

  @GetMapping("/{projectId:[0-9]+}/benefit-preview")
  @Operation(summary = "[B-02] 금액별 받을 혜택 미리보기")
  public Preview benefitPreview(
      @PathVariable long projectId,
      @RequestParam long amount,
      @AuthenticationPrincipal LoginMember me) {
    return queries.benefitPreview(projectId, amount, me);
  }
}
