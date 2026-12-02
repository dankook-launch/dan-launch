package kr.ac.dankook.launch.common.error;

import java.util.Map;

public class BusinessException extends RuntimeException {
  private final ErrorCode code;
  private final Map<String, Object> details; // 예: BENEFIT_CHANGED 일 때 새 혜택 목록

  public BusinessException(ErrorCode code) {
    this(code, Map.of());
  }

  public BusinessException(ErrorCode code, Map<String, Object> details) {
    super(code.message());
    this.code = code;
    this.details = details;
  }

  public ErrorCode code() {
    return code;
  }

  public Map<String, Object> details() {
    return details;
  }
}
