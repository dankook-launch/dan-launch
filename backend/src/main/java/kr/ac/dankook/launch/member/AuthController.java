package kr.ac.dankook.launch.member;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.security.LoginMember;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.authentication.*;
import org.springframework.security.core.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "회원 인증")
public class AuthController {
  private final AuthenticationManager manager;
  private final SecurityContextRepository contexts;
  private final NamedParameterJdbcTemplate jdbc;

  public AuthController(
      AuthenticationManager manager,
      SecurityContextRepository contexts,
      NamedParameterJdbcTemplate jdbc) {
    this.manager = manager;
    this.contexts = contexts;
    this.jdbc = jdbc;
  }

  public record LoginRequest(
      @NotBlank @Email @Size(max = 100) String email, @NotBlank String password) {}

  public record Me(long memberId, String email, String name, String department, String role) {}

  @PostMapping("/login")
  @Operation(summary = "[A-11] 로그인")
  public Me login(
      @Valid @RequestBody LoginRequest body, HttpServletRequest req, HttpServletResponse res) {
    Authentication auth;
    try {
      auth =
          manager.authenticate(
              UsernamePasswordAuthenticationToken.unauthenticated(
                  body.email().trim().toLowerCase(Locale.ROOT), body.password()));
    } catch (AuthenticationException e) {
      throw new BusinessException(AuthErrorCode.INVALID_CREDENTIALS);
    }
    req.getSession(true);
    req.changeSessionId();
    var csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
    csrf.saveToken(null, req, res);
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(auth);
    SecurityContextHolder.setContext(context);
    contexts.saveContext(context, req, res);
    return me((LoginMember) auth.getPrincipal());
  }

  @GetMapping("/me")
  @Operation(summary = "[A-11] 현재 로그인 회원")
  public Me me(@AuthenticationPrincipal LoginMember member) {
    if (member == null) throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
    return jdbc.queryForObject(
        "SELECT member_id,email,name,department,role FROM member WHERE member_id=:id",
        Map.of("id", member.memberId()),
        (rs, n) ->
            new Me(
                rs.getLong("member_id"),
                rs.getString("email"),
                rs.getString("name"),
                rs.getString("department"),
                rs.getString("role")));
  }
}
