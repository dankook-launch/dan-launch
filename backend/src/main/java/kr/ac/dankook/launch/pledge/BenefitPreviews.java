package kr.ac.dankook.launch.pledge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import kr.ac.dankook.launch.pledge.PledgeViews.BenefitView;
import kr.ac.dankook.launch.pledge.PledgeViews.Preview;
import kr.ac.dankook.launch.pledge.PledgeViews.PreviewBenefit;

/** 혜택 행 → 화면 형식 변환. 계산은 항상 {@link BenefitCalculator} 에 맡긴다. */
final class BenefitPreviews {
  private BenefitPreviews() {}

  /** rows 는 min_amount 오름차순. 상한 = 다음 그룹 min_amount − 1, 마지막은 null (BR-05). */
  static List<BenefitView> views(List<BenefitRow> rows) {
    List<BenefitView> out = new ArrayList<>(rows.size());
    for (int i = 0; i < rows.size(); i++) {
      BenefitRow r = rows.get(i);
      out.add(
          new BenefitView(
              r.minAmount(),
              upper(rows, i),
              r.name(),
              r.description(),
              r.capacity(),
              r.remaining(),
              !r.available()));
    }
    return out;
  }

  static Preview preview(BenefitPolicy policy, long amount, List<BenefitRow> rows) {
    List<Long> target = BenefitCalculator.target(policy, amount, rows);
    Set<Long> targetSet = new HashSet<>(target);
    List<PreviewBenefit> benefits = new ArrayList<>(rows.size());
    for (int i = 0; i < rows.size(); i++) {
      BenefitRow r = rows.get(i);
      benefits.add(
          new PreviewBenefit(
              r.minAmount(),
              upper(rows, i),
              r.name(),
              r.description(),
              r.capacity(),
              r.remaining(),
              !r.available(),
              r.minAmount() <= amount,
              targetSet.contains(r.minAmount())));
    }
    return new Preview(amount, policy.name(), target.isEmpty(), target, benefits);
  }

  private static Long upper(List<BenefitRow> rows, int i) {
    return i + 1 < rows.size() ? rows.get(i + 1).minAmount() - 1 : null;
  }
}
