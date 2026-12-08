package kr.ac.dankook.launch.member;

import jakarta.validation.constraints.*;
import java.util.Locale;

public record SignupRequest(
    @NotBlank(message = "이메일을 입력해 주세요.") @Email(message = "이메일 형식을 확인해 주세요.") @Size(max = 100)
        String email,
    @NotBlank @Size(min = 8, max = 64, message = "비밀번호는 8~64자입니다.") String password,
    @NotBlank(message = "비밀번호 확인을 입력해 주세요.") String passwordConfirm,
    @NotBlank(message = "이름을 입력해 주세요.") @Size(max = 30) String name,
    @Size(max = 50) String department,
    boolean agreePrivacy,
    boolean agreeThirdParty) {
  public SignupRequest {
    if (email != null) email = email.trim().toLowerCase(Locale.ROOT);
    if (name != null) name = name.trim();
  }
}
