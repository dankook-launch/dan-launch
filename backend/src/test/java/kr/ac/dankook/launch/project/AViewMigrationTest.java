package kr.ac.dankook.launch.project;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class AViewMigrationTest {
  @Container static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

  @Test
  void aViewUpgradesDatabaseWithAlreadyAppliedBVersions(@TempDir Path oldMigrations)
      throws Exception {
    for (String file :
        new String[] {"V1__baseline.sql", "V201__b_views.sql", "V202__b_progress_index_only.sql"}) {
      try (var input = new ClassPathResource("db/migration/" + file).getInputStream()) {
        Files.copy(input, oldMigrations.resolve(file));
      }
    }
    Flyway.configure()
        .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
        .locations("filesystem:" + oldMigrations.toAbsolutePath().toString().replace('\\', '/'))
        .load()
        .migrate();
    var upgraded =
        Flyway.configure()
            .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
            .locations("classpath:db/migration")
            .outOfOrder(true)
            .load();
    // A's lower-number view plus Q3's new C/D migrations all upgrade an existing B database.
    assertThat(upgraded.migrate().migrationsExecuted).isEqualTo(3);
    assertThat(upgraded.migrate().migrationsExecuted).isZero();
    try (var connection =
            DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        var statement = connection.createStatement();
        var rows = statement.executeQuery("SELECT count(*) FROM v_review_pending")) {
      assertThat(rows.next()).isTrue();
      assertThat(rows.getLong(1)).isZero();
    }
  }
}
