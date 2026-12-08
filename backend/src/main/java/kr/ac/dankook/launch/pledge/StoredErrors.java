package kr.ac.dankook.launch.pledge;

import kr.ac.dankook.launch.common.error.BusinessException;
import kr.ac.dankook.launch.common.error.CommonErrorCode;
import kr.ac.dankook.launch.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 요청 키에 저장된 실패 코드로 같은 오류 응답을 다시 만든다 (공통 7.5-4). */
final class StoredErrors {
  private StoredErrors() {}

  /** 이미 FAILED 로 기록된 키의 재전송. Facade 는 이 예외에 대해 실패를 다시 기록하지 않는다. */
  static final class ReplayedFailure extends BusinessException {
    ReplayedFailure(ErrorCode code) {
      super(code);
    }
  }

  private record Stored(String name, HttpStatus status, String message) implements ErrorCode {}

  static ReplayedFailure replay(String errorCode) {
    return new ReplayedFailure(resolve(errorCode));
  }

  static ErrorCode resolve(String code) {
    if (code == null) return CommonErrorCode.INVALID_STATE;
    // C persists failures in VARCHAR(20). Restore this existing 21-character API code
    // without changing the shared schema or the public first/replayed response contract.
    if ("PLEDGE_NOT_CANCELABL".equals(code)) return PledgeErrorCode.PLEDGE_NOT_CANCELABLE;
    for (PledgeErrorCode c : PledgeErrorCode.values()) if (c.name().equals(code)) return c;
    for (CommonErrorCode c : CommonErrorCode.values()) if (c.name().equals(code)) return c;
    // 다른 역할 enum 의 코드는 공통 6.2 표의 문구로 복원한다.
    return switch (code) {
      case "INSUFFICIENT_BALANCE" ->
          new Stored(code, HttpStatus.CONFLICT, "잔액이 부족합니다. 충전 후 다시 시도해 주세요.");
      case "ALREADY_REFUNDED" -> new Stored(code, HttpStatus.CONFLICT, "이미 환불이 등록된 결제입니다.");
      default -> new Stored(code, HttpStatus.CONFLICT, CommonErrorCode.INVALID_STATE.message());
    };
  }

  /**
   * 실패 기록 자체가 실패해도(예: 코드 이름이 request_key.result_type VARCHAR(20) 보다 김) 사용자에게는 원래 업무 오류를 보여준다.
   */
  static void recordQuietly(Runnable record) {
    try {
      record.run();
    } catch (RuntimeException ex) {
      LOG.warn("요청 키 실패 기록에 실패했습니다: {}", ex.toString());
    }
  }

  private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(StoredErrors.class);

  /** 다른 회원의 키이거나 처리 중인 키에는 실패를 기록하면 안 된다. */
  static boolean shouldRecord(BusinessException e) {
    if (e instanceof ReplayedFailure) return false;
    String n = e.code().name();
    return !n.equals(CommonErrorCode.REQUEST_KEY_MISMATCH.name())
        && !n.equals(CommonErrorCode.REQUEST_IN_PROGRESS.name());
  }
}
