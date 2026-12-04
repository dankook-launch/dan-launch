package kr.ac.dankook.launch.wallet;

import kr.ac.dankook.launch.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

public enum WalletErrorCode implements ErrorCode {
  INSUFFICIENT_BALANCE(HttpStatus.CONFLICT, "잔액이 부족합니다. 충전 후 다시 시도해 주세요."),
  CHARGE_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "충전은 1회 1,000원 이상 500,000원 이하입니다.");
  private final HttpStatus status;
  private final String message;
  WalletErrorCode(HttpStatus status, String message) { this.status = status; this.message = message; }
  public HttpStatus status() { return status; }
  public String message() { return message; }
}
