package kr.ac.dankook.launch.project;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import kr.ac.dankook.launch.common.security.LoginMember;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/reviews")
@Tag(name = "관리자 심사")
public class AdminReviewController {
  private final ReviewService reviews;

  public AdminReviewController(ReviewService reviews) {
    this.reviews = reviews;
  }

  public record DecisionForm(
      @NotNull @Pattern(regexp = "APPROVED|REVISION|REJECTED") String decision,
      @Size(max = 500) String reason) {}

  @GetMapping
  @Operation(summary = "[A-07] 심사 대기 목록")
  public List<ReviewService.Pending> list(@AuthenticationPrincipal LoginMember me) {
    return reviews.pending(me);
  }

  @GetMapping("/{projectId}")
  @Operation(summary = "[A-07] 심사 상세")
  public ReviewService.Detail detail(
      @AuthenticationPrincipal LoginMember me, @PathVariable long projectId) {
    return reviews.detail(me, projectId);
  }

  @PostMapping("/{projectId}/decision")
  @Operation(summary = "[A-07,A-08] 승인·보완·반려와 등록비 환불")
  public ReviewService.Decision decide(
      @AuthenticationPrincipal LoginMember me,
      @PathVariable long projectId,
      @Valid @RequestBody DecisionForm form) {
    return reviews.decide(me, projectId, form.decision(), form.reason());
  }
}
