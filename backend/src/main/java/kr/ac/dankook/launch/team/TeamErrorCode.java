package kr.ac.dankook.launch.team;

import kr.ac.dankook.launch.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum TeamErrorCode implements ErrorCode {
  MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "가입하지 않은 이메일입니다."),
  ALREADY_ACTIVE_MEMBER(HttpStatus.CONFLICT, "이미 활동 중인 팀원입니다."),
  LEADER_MUST_DELEGATE(HttpStatus.CONFLICT, "대표 권한을 위임한 뒤 탈퇴할 수 있습니다."),
  INVALID_TARGET(HttpStatus.CONFLICT, "활동 중인 다른 팀원을 선택해 주세요.");
  private final HttpStatus status;
  private final String message;

  TeamErrorCode(HttpStatus status, String message) {
    this.status = status;
    this.message = message;
  }

  public HttpStatus status() {
    return status;
  }

  public String message() {
    return message;
  }
}
