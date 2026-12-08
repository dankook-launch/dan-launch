package kr.ac.dankook.launch.settle.demo;

import java.util.Map;
import kr.ac.dankook.launch.settle.FaultInjector;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** D.6: demo only; persisted attempt count makes retry/restart recoverable. */
@Component
@Primary
@Profile("demo")
public class DemoFaultInjector implements FaultInjector {
  private final NamedParameterJdbcTemplate jdbc;

  public DemoFaultInjector(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public void beforeRefund(long refundId, long paymentId) {
    boolean fail =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                """
                SELECT EXISTS (SELECT 1 FROM refund r JOIN payment p ON p.payment_id=r.payment_id
                  JOIN member m ON m.member_id=p.member_id
                  WHERE r.refund_id=:refund AND p.payment_id=:payment
                    AND r.reason='FUNDING_FAILED' AND r.attempt_count=0 AND strpos(m.email,'+rf')>0)
                """,
                Map.of("refund", refundId, "payment", paymentId),
                Boolean.class));
    if (fail) throw new IllegalStateException("DEMO: first funding-failed refund attempt");
  }

  @Override
  public void beforePayout(long settlementId) {}
}
