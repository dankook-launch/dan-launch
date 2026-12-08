package kr.ac.dankook.launch.project;

import java.util.*;
import kr.ac.dankook.launch.common.port.WalletService;
import org.slf4j.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ProjectStartService {
  private static final Logger log = LoggerFactory.getLogger(ProjectStartService.class);
  private final org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc;
  private final ProjectRepository repo;
  private final WalletService wallets;
  private final TransactionTemplate tx;

  public ProjectStartService(
      org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc,
      ProjectRepository repo,
      WalletService wallets,
      PlatformTransactionManager manager) {
    this.jdbc = jdbc;
    this.repo = repo;
    this.wallets = wallets;
    tx = new TransactionTemplate(manager);
    tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  public void startDueProjects() {
    var ids =
        jdbc.queryForList(
            "SELECT project_id FROM project WHERE status='APPROVED' AND start_at<=clock_timestamp()"
                + " ORDER BY start_at,project_id LIMIT 100",
            Map.of(),
            Long.class);
    for (long id : ids)
      try {
        tx.executeWithoutResult(
            status -> {
              var locked =
                  jdbc.queryForList(
                      "SELECT project_id FROM project WHERE project_id=:id AND status='APPROVED'"
                          + " AND start_at<=clock_timestamp() FOR UPDATE SKIP LOCKED",
                      Map.of("id", id),
                      Long.class);
              if (locked.isEmpty()) return;
              wallets.createProjectWallet(id);
              repo.status(id, "ONGOING");
            });
      } catch (RuntimeException e) {
        log.error("Project start failed; next run retries projectId={}", id, e);
      }
  }
}
