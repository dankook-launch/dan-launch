package kr.ac.dankook.launch.pledge;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** B.4 API 요청·응답 형식. 필드 이름은 문서 명세 그대로 (프론트 api.ts 와 1:1). */
public final class PledgeViews {
  private PledgeViews() {}

  // ---------- 공개 조회 ----------

  /** maxAmount = 다음 그룹 min_amount − 1, 마지막 그룹은 null("이상"). */
  public record BenefitView(
      long minAmount,
      Long maxAmount,
      String name,
      String description,
      Integer capacity,
      Integer remaining,
      boolean soldOut) {}

  public record PreviewBenefit(
      long minAmount,
      Long maxAmount,
      String name,
      String description,
      Integer capacity,
      Integer remaining,
      boolean soldOut,
      boolean eligible,
      boolean target) {}

  public record Preview(
      long amount,
      String policy,
      boolean cheerOnly,
      List<Long> targetMinAmounts,
      List<PreviewBenefit> benefits) {}

  public record PledgePreview(
      long amount,
      String policy,
      boolean cheerOnly,
      List<Long> targetMinAmounts,
      List<PreviewBenefit> benefits,
      boolean open,
      long balance,
      long expectedBalance,
      boolean insufficient) {}

  public record ProjectCard(
      long projectId,
      String name,
      String tagline,
      String category,
      String imageUrl,
      String progressStage,
      String teamName,
      long goalAmount,
      long raisedAmount,
      int percent,
      OffsetDateTime endAt) {}

  public record ProjectPublic(
      long projectId,
      String name,
      String tagline,
      String category,
      String imageUrl,
      String videoUrl,
      String demoUrl,
      String problemDescription,
      String progressStage,
      String teamName,
      String status,
      long goalAmount,
      long raisedAmount,
      int percent,
      long supporterCount,
      OffsetDateTime startAt,
      OffsetDateTime endAt,
      LocalDate releaseDueDate,
      OffsetDateTime releasedAt,
      String releaseUrl,
      String benefitPolicy,
      List<BenefitView> benefits,
      boolean canPledge,
      boolean isTeamMember) {}

  // ---------- 후원 ----------

  public record PledgeRequest(
      @NotNull(message = "후원 금액을 입력해 주세요.") @Min(value = 1000, message = "후원은 1,000원 이상입니다.")
          Long amount,
      @NotNull(message = "확인한 혜택 목록이 필요합니다.") List<Long> expectedMinAmounts) {}

  public record GrantedBenefit(long minAmount, String name) {}

  public record PledgeResult(
      long pledgeId,
      long projectId,
      String projectName,
      long amount,
      long deducted,
      long balanceAfter,
      OffsetDateTime pledgedAt,
      List<GrantedBenefit> grantedBenefits,
      boolean replay) {}

  public record CancelResult(long pledgeId, long refundId, long refundedAmount, boolean replay) {}

  // ---------- 내 후원 ----------

  public record RefundView(String status, String reason, OffsetDateTime completedAt) {}

  public record MyPledgeBenefit(
      long minAmount,
      String name,
      String grantStatus,
      String deliveryStatus,
      String method,
      String codeUrl) {}

  public record MyPledge(
      long pledgeId,
      long projectId,
      String projectName,
      String imageUrl,
      String projectStatus,
      long amount,
      String status,
      OffsetDateTime pledgedAt,
      OffsetDateTime canceledAt,
      boolean cancelable,
      RefundView refund,
      List<MyPledgeBenefit> benefits) {}

  // ---------- 혜택 그룹 편집 ----------

  public record BenefitInput(
      @NotNull(message = "최소 금액을 입력해 주세요.") @Min(value = 1000, message = "최소 금액은 1,000원 이상입니다.")
          Long minAmount,
      @NotBlank(message = "혜택 이름을 입력해 주세요.") @Size(max = 50, message = "혜택 이름은 50자 이하입니다.")
          String name,
      @NotBlank(message = "혜택 내용을 입력해 주세요.") @Size(max = 1000, message = "혜택 내용은 1,000자 이하입니다.")
          String description,
      @Min(value = 1, message = "선착순 인원은 1명 이상입니다.") Integer capacity) {}

  public record BenefitsRequest(
      @NotNull(message = "혜택 목록이 필요합니다.") @Size(max = 10, message = "혜택 그룹은 최대 10개입니다.") @Valid
          List<BenefitInput> benefits) {}

  public record ManagedBenefit(
      long minAmount, String name, String description, Integer capacity, Integer remaining) {}

  public record ManagedBenefits(String policy, boolean editable, List<ManagedBenefit> benefits) {}
}
