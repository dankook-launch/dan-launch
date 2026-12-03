package kr.ac.dankook.launch.pledge;

/** benefit 테이블 한 행. capacity == null 이면 무제한. */
public record BenefitRow(
    long minAmount, String name, String description, Integer capacity, Integer remaining) {
  public boolean available() {
    return capacity == null || remaining > 0;
  }
}
