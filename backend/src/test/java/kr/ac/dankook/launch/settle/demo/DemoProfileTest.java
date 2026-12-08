package kr.ac.dankook.launch.settle.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import kr.ac.dankook.launch.settle.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

class DemoProfileTest {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withBean(NamedParameterJdbcTemplate.class, () -> mock(NamedParameterJdbcTemplate.class))
          .withUserConfiguration(NoFaultInjector.class, DemoFaultInjector.class);

  @Test
  void normalProfileHasNoDemoFailureInjection() {
    runner.run(
        c -> {
          assertThat(c).doesNotHaveBean(DemoFaultInjector.class);
          assertThat(c.getBean(FaultInjector.class)).isInstanceOf(NoFaultInjector.class);
        });
  }

  @Test
  void demoExplicitlySelectsDemoFailureInjection() {
    runner
        .withPropertyValues("spring.profiles.active=demo")
        .run(c -> assertThat(c.getBean(FaultInjector.class)).isInstanceOf(DemoFaultInjector.class));
  }
}
