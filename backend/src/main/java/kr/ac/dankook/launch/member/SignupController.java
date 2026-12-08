package kr.ac.dankook.launch.member;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "회원 인증")
public class SignupController {
  private final SignupService service;

  public SignupController(SignupService service) {
    this.service = service;
  }

  @PostMapping("/signup")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "[A-01] 회원가입 및 0원 지갑 생성")
  public Map<String, Long> signup(@Valid @RequestBody SignupRequest form) {
    return Map.of("memberId", service.signup(form));
  }
}
