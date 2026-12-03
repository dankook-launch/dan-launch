package kr.ac.dankook.launch.pledge;

import kr.ac.dankook.launch.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 공통 6.2 표의 B 오류 코드. 프론트도 이 이름으로 분기한다. */
public enum PledgeErrorCode implements ErrorCode {
  PROJECT_NOT_OPEN(HttpStatus.CONFLICT, "모집 중인 프로젝트가 아니거나 모집이 종료되었습니다."),
  BENEFIT_CHANGED(HttpStatus.CONFLICT, "선착순 마감으로 받을 혜택이 바뀌었습니다. 다시 확인해 주세요."),
  PLEDGE_NOT_CANCELABLE(HttpStatus.CONFLICT, "취소할 수 없는 후원입니다.");

  private final HttpStatus status;
  private final String message;

  PledgeErrorCode(HttpStatus status, String message) {
    this.status = status;
    this.message = message;
  }

  @Override
  public HttpStatus status() {
    return status;
  }

  @Override
  public String message() {
    return message;
  }
}
