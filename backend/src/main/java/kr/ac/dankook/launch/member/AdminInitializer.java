package kr.ac.dankook.launch.member;

import java.util.*;
import kr.ac.dankook.launch.common.port.WalletService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AdminInitializer implements ApplicationRunner {
  private final NamedParameterJdbcTemplate jdbc;
  private final PasswordEncoder encoder;
  private final WalletService wallets;
  private final String email, password;

  public AdminInitializer(
      NamedParameterJdbcTemplate jdbc,
      PasswordEncoder encoder,
      WalletService wallets,
      @Value("${app.admin.email}") String email,
      @Value("${app.admin.password}") String password) {
    this.jdbc = jdbc;
    this.encoder = encoder;
    this.wallets = wallets;
    this.email = email.trim().toLowerCase(Locale.ROOT);
    this.password = password;
  }

  @Override
  @Transactional
  public void run(ApplicationArguments args) {
    var ids =
        jdbc.query(
            """
            INSERT INTO member(email,password_hash,name,role,privacy_consent_at)
            VALUES (:email,:hash,'관리자','ADMIN',clock_timestamp())
            ON CONFLICT (email) DO NOTHING RETURNING member_id
            """,
            Map.of("email", email, "hash", encoder.encode(password)),
            (rs, n) -> rs.getLong(1));
    ids.forEach(wallets::createMemberWallet);
  }
}
