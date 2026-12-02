package kr.ac.dankook.launch.common.port.temp;

import java.util.Map;
import kr.ac.dankook.launch.common.port.WalletService;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Phase 0 only. C removes this bean when the real wallet implementation is merged. */
@Service
public class TemporaryWalletService implements WalletService {
  private final NamedParameterJdbcTemplate jdbc;

  public TemporaryWalletService(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public long createMemberWallet(long memberId) {
    return jdbc.queryForObject(
        "INSERT INTO wallet(owner_type,member_id,balance) VALUES ('MEMBER',:id,0) RETURNING"
            + " wallet_id",
        Map.of("id", memberId),
        Long.class);
  }

  @Transactional(propagation = Propagation.MANDATORY)
  public long createProjectWallet(long projectId) {
    jdbc.update(
        "INSERT INTO wallet(owner_type,project_id,balance) VALUES ('PROJECT',:id,0) ON CONFLICT DO"
            + " NOTHING",
        Map.of("id", projectId));
    return projectWalletId(projectId);
  }

  public long memberWalletId(long id) {
    return id("member_id", id);
  }

  public long projectWalletId(long id) {
    return id("project_id", id);
  }

  private long id(String column, long id) {
    return jdbc.queryForObject(
        "SELECT wallet_id FROM wallet WHERE " + column + "=:id", Map.of("id", id), Long.class);
  }

  public long platformWalletId() {
    return jdbc.queryForObject(
        "SELECT wallet_id FROM wallet WHERE owner_type='PLATFORM'", Map.of(), Long.class);
  }

  public long balanceOf(long id) {
    return jdbc.queryForObject(
        "SELECT balance FROM wallet WHERE wallet_id=:id", Map.of("id", id), Long.class);
  }
}
