package kr.ac.dankook.launch.project;

import kr.ac.dankook.launch.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum ProjectErrorCode implements ErrorCode {
  PROJECT_FIELD_LOCKED(HttpStatus.CONFLICT, "현재 상태에서 수정할 수 없는 항목입니다."),
  REVIEW_INCOMPLETE(HttpStatus.UNPROCESSABLE_ENTITY, "심사에 필요한 항목을 확인해 주세요.");
  private final HttpStatus status;
  private final String message;

  ProjectErrorCode(HttpStatus status, String message) {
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
