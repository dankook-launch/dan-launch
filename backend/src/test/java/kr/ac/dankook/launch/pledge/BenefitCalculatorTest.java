package kr.ac.dankook.launch.pledge;

import static kr.ac.dankook.launch.pledge.BenefitPolicy.CUMULATIVE;
import static kr.ac.dankook.launch.pledge.BenefitPolicy.SINGLE;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** B.2 표 (요구사항 3.1.1): 혜택1=3,000 무제한, 혜택2=10,000 무제한, 혜택3=20,000 정원 10. */
class BenefitCalculatorTest {
  private static List<BenefitRow> rows(int remaining3) {
    return List.of(
        new BenefitRow(3000, "혜택 1", "d", null, null),
        new BenefitRow(10000, "혜택 2", "d", null, null),
        new BenefitRow(20000, "혜택 3", "d", 10, remaining3));
  }

  @Test
  void 금액_2000은_혜택없음() {
    assertThat(BenefitCalculator.target(CUMULATIVE, 2000, rows(10))).isEmpty();
    assertThat(BenefitCalculator.target(SINGLE, 2000, rows(10))).isEmpty();
  }

  @Test
  void 금액_5000() {
    assertThat(BenefitCalculator.target(CUMULATIVE, 5000, rows(10))).containsExactly(3000L);
    assertThat(BenefitCalculator.target(SINGLE, 5000, rows(10))).containsExactly(3000L);
  }

  @Test
  void 금액_15000() {
    assertThat(BenefitCalculator.target(CUMULATIVE, 15000, rows(10)))
        .containsExactly(3000L, 10000L);
    assertThat(BenefitCalculator.target(SINGLE, 15000, rows(10))).containsExactly(10000L);
  }

  @Test
  void 금액_25000() {
    assertThat(BenefitCalculator.target(CUMULATIVE, 25000, rows(10)))
        .containsExactly(3000L, 10000L, 20000L);
    assertThat(BenefitCalculator.target(SINGLE, 25000, rows(10))).containsExactly(20000L);
  }

  @Test
  void 금액_25000_혜택3_마감() {
    assertThat(BenefitCalculator.target(CUMULATIVE, 25000, rows(0)))
        .containsExactly(3000L, 10000L);
    assertThat(BenefitCalculator.target(SINGLE, 25000, rows(0))).containsExactly(10000L);
  }

  @Test
  void 경계값_최소금액과_같으면_자격() {
    assertThat(BenefitCalculator.target(CUMULATIVE, 3000, rows(10))).containsExactly(3000L);
    assertThat(BenefitCalculator.target(CUMULATIVE, 2999, rows(10))).isEmpty();
  }

  @Test
  void 입력_순서와_무관하게_오름차순() {
    List<BenefitRow> shuffled = List.of(rows(10).get(2), rows(10).get(0), rows(10).get(1));
    assertThat(BenefitCalculator.target(CUMULATIVE, 25000, shuffled))
        .containsExactly(3000L, 10000L, 20000L);
  }

  @Test
  void 미리보기_금액구간_상한은_다음그룹_직전() {
    var views = BenefitPreviews.views(rows(0));
    assertThat(views.get(0).maxAmount()).isEqualTo(9999L);
    assertThat(views.get(1).maxAmount()).isEqualTo(19999L);
    assertThat(views.get(2).maxAmount()).isNull();
    assertThat(views.get(2).soldOut()).isTrue();
  }
}
