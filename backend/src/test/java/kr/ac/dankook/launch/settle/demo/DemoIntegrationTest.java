package kr.ac.dankook.launch.settle.demo;

import static org.assertj.core.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import kr.ac.dankook.launch.settle.closing.ClosingService;
import kr.ac.dankook.launch.settle.refund.RefundBatchService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.context.*;
import org.testcontainers.containers.PostgreSQLContainer;

@SpringBootTest(properties = "app.scheduler.enabled=false")
@ActiveProfiles({"test", "demo"})
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DemoIntegrationTest {
  static final PostgreSQLContainer<?> DB = new PostgreSQLContainer<>("postgres:16");

  static {
    DB.start();
  }

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", DB::getJdbcUrl);
    r.add("spring.datasource.username", DB::getUsername);
    r.add("spring.datasource.password", DB::getPassword);
  }

  @Autowired NamedParameterJdbcTemplate jdbc;
  @Autowired DemoDataLoader loader;
  @Autowired ClosingService closing;
  @Autowired RefundBatchService refunds;

  long count(String sql) {
    return jdbc.queryForObject(sql, Map.of(), Long.class);
  }

  @Test
  @Order(1)
  void seedsThroughRealServicesAndSkipsExistingDatabase() throws Exception {
    assertThat(count("SELECT count(*) FROM member")).isEqualTo(9);
    assertThat(count("SELECT count(*) FROM team")).isEqualTo(2);
    assertThat(count("SELECT count(*) FROM project")).isEqualTo(8);
    assertThat(count("SELECT count(*) FROM project WHERE status='ONGOING'")).isEqualTo(5);
    assertThat(count("SELECT count(*) FROM project WHERE status='DRAFT'")).isEqualTo(2);
    assertThat(count("SELECT count(*) FROM project WHERE status='IN_REVIEW'")).isEqualTo(1);
    assertThat(count("SELECT count(*) FROM review WHERE decision='REVISION'")).isEqualTo(1);
    assertThat(count("SELECT count(*) FROM pledge WHERE status='PAID'")).isEqualTo(6);
    assertThat(count("SELECT count(*) FROM payment WHERE type='REG_FEE'")).isEqualTo(7);
    long transfers = count("SELECT count(*) FROM transfer");
    loader.run(new DefaultApplicationArguments());
    assertThat(count("SELECT count(*) FROM member")).isEqualTo(9);
    assertThat(count("SELECT count(*) FROM transfer")).isEqualTo(transfers);
    assertThat(count("SELECT count(*) FROM project")).isEqualTo(8);
  }

  @Test
  @Order(2)
  void failedRefundPersistsAttemptAndExplicitRetryPaysExactlyOnce() {
    long project = count("SELECT project_id FROM project WHERE name='P4'");
    // Test-only clock metadata; real service creates the refund and performs every money move.
    jdbc.update(
        "UPDATE project SET end_at=clock_timestamp()-interval '1 second' WHERE project_id=:id",
        Map.of("id", project));
    closing.closeDueProjects();
    refunds.runPending();
    assertThat(count("SELECT count(*) FROM refund WHERE status='FAILED'")).isEqualTo(1);
    assertThat(count("SELECT count(*) FROM refund WHERE status='DONE'")).isEqualTo(2);
    long id = count("SELECT refund_id FROM refund WHERE status='FAILED'");
    assertThat(count("SELECT attempt_count FROM refund WHERE status='FAILED'")).isEqualTo(1);
    refunds.runPending();
    assertThat(count("SELECT count(*) FROM refund WHERE status='FAILED'")).isEqualTo(1);
    var result = refunds.retry(id);
    assertThat(result.completed()).isEqualTo(1);
    assertThat(result.failed()).isZero();
    assertThat(count("SELECT count(*) FROM refund WHERE status='DONE'")).isEqualTo(3);
    assertThat(count("SELECT count(*) FROM transfer WHERE type='REFUND'")).isEqualTo(3);
    assertThatThrownBy(() -> refunds.retry(id))
        .isInstanceOf(kr.ac.dankook.launch.common.error.BusinessException.class);
    assertThat(count("SELECT count(*) FROM transfer WHERE type='REFUND'")).isEqualTo(3);
  }

  @AfterEach
  void integrity() throws Exception {
    String sql = new ClassPathResource("integrity.sql").getContentAsString(StandardCharsets.UTF_8);
    for (String s : sql.split(";"))
      if (!s.isBlank()) assertThat(jdbc.queryForList(s, Map.of())).isEmpty();
  }
}
