package kr.ac.dankook.launch.common.security;

import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;

@Service
public class LoginMemberService implements UserDetailsService {
  private final NamedParameterJdbcTemplate jdbc;

  public LoginMemberService(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public UserDetails loadUserByUsername(String email) {
    return jdbc
        .query(
            "SELECT member_id,email,name,role,password_hash FROM member WHERE"
                + " email=lower(trim(:email))",
            Map.of("email", email),
            (rs, n) ->
                new LoginMember(
                    rs.getLong("member_id"),
                    rs.getString("email"),
                    rs.getString("name"),
                    rs.getString("role"),
                    rs.getString("password_hash")))
        .stream()
        .findFirst()
        .orElseThrow(() -> new UsernameNotFoundException("회원이 없습니다."));
  }
}
