package kr.ac.dankook.launch.wallet;

import java.util.Map;
import kr.ac.dankook.launch.common.port.WalletService;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class WalletServiceImpl implements WalletService {
  private final NamedParameterJdbcTemplate jdbc;
  public WalletServiceImpl(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
  @Transactional(propagation = Propagation.MANDATORY)
  public long createMemberWallet(long memberId) {
    return jdbc.queryForObject("INSERT INTO wallet(owner_type,member_id,balance) VALUES ('MEMBER',:id,0) RETURNING wallet_id", Map.of("id",memberId), Long.class);
  }
  @Transactional(propagation = Propagation.MANDATORY)
  public long createProjectWallet(long projectId) {
    jdbc.update("INSERT INTO wallet(owner_type,project_id,balance) VALUES ('PROJECT',:id,0) ON CONFLICT (project_id) DO NOTHING", Map.of("id",projectId));
    return projectWalletId(projectId);
  }
  public long memberWalletId(long id) { return required("SELECT wallet_id FROM wallet WHERE member_id=:id", Map.of("id", id)); }
  public long projectWalletId(long id) { return required("SELECT wallet_id FROM wallet WHERE project_id=:id", Map.of("id", id)); }
  public long platformWalletId() { return required("SELECT wallet_id FROM wallet WHERE owner_type='PLATFORM'", Map.of()); }
  public long balanceOf(long id) { return required("SELECT balance FROM wallet WHERE wallet_id=:id", Map.of("id", id)); }
  private long required(String sql, Map<String,?> params) {
    var rows = jdbc.queryForList(sql, params, Long.class);
    if (rows.size()!=1) throw new IllegalStateException("지갑 데이터가 없거나 중복되었습니다.");
    return rows.getFirst();
  }
}
