package kr.ac.dankook.launch.member;

import java.nio.charset.StandardCharsets;
import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.WalletService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SignupService {
  private final NamedParameterJdbcTemplate jdbc;
  private final PasswordEncoder encoder;
  private final WalletService wallets;

  public SignupService(
      NamedParameterJdbcTemplate jdbc, PasswordEncoder encoder, WalletService wallets) {
    this.jdbc = jdbc;
    this.encoder = encoder;
    this.wallets = wallets;
  }

  @Transactional
  public long signup(SignupRequest form) {
    Map<String, String> fields = new LinkedHashMap<>();
    if (!form.agreePrivacy() || !form.agreeThirdParty())
      fields.put("agreements", "두 동의 항목을 모두 확인해 주세요.");
    if (!form.password().equals(form.passwordConfirm()))
      fields.put("passwordConfirm", "비밀번호가 일치하지 않습니다.");
    if (form.password().getBytes(StandardCharsets.UTF_8).length > 72)
      fields.put("password", "비밀번호는 UTF-8 기준 72바이트 이내로 입력해 주세요.");
    if (!fields.isEmpty())
      throw new InputValidationException(CommonErrorCode.INVALID_INPUT, fields);
    var params =
        new MapSqlParameterSource()
            .addValue("email", form.email())
            .addValue("hash", encoder.encode(form.password()))
            .addValue("name", form.name())
            .addValue("department", form.department());
    long id;
    try {
      id =
          jdbc.queryForObject(
              """
              INSERT INTO member(email,password_hash,name,department,privacy_consent_at)
              VALUES (:email,:hash,:name,:department,clock_timestamp()) RETURNING member_id
              """,
              params,
              Long.class);
    } catch (DataIntegrityViolationException e) {
      if (Constraints.violated(e, "uq_member_email"))
        throw new InputValidationException(
            AuthErrorCode.EMAIL_DUPLICATED, Map.of("email", "이미 가입된 이메일입니다."));
      throw e;
    }
    wallets.createMemberWallet(id);
    return id;
  }
}
