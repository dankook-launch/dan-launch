package kr.ac.dankook.launch.pledge;

import java.util.Comparator;
import java.util.List;

/**
 * BR-07, BR-08, BR-20, B-04 혜택 계산 (B.2). 미리보기 API와 후원 트랜잭션이 이 함수 하나를 쓴다. 프론트는 계산하지 않고 서버 미리보기 결과만
 * 표시한다.
 */
public final class BenefitCalculator {
  private BenefitCalculator() {}

  /** 받을 혜택 그룹의 min_amount 목록(오름차순). 빈 목록이면 '혜택 없는 응원 후원'(BR-06) */
  public static List<Long> target(BenefitPolicy policy, long amount, List<BenefitRow> rows) {
    List<BenefitRow> eligible =
        rows.stream()
            .filter(r -> r.minAmount() <= amount) // 자격 (BR-07)
            .filter(BenefitRow::available) // 선착순 마감 그룹 제외 (BR-08)
            .sorted(Comparator.comparingLong(BenefitRow::minAmount))
            .toList();
    if (eligible.isEmpty()) return List.of();
    return switch (policy) {
      case CUMULATIVE -> eligible.stream().map(BenefitRow::minAmount).toList();
      case SINGLE -> List.of(eligible.get(eligible.size() - 1).minAmount());
    };
  }
}
