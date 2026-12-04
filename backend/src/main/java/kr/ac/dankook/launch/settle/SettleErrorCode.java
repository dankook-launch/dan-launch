package kr.ac.dankook.launch.settle;

import kr.ac.dankook.launch.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** D.2의 환불 오류. 나머지 D 오류는 해당 기능 구현 시 추가한다. */
public enum SettleErrorCode implements ErrorCode {
    ALREADY_REFUNDED(HttpStatus.CONFLICT, "이미 환불이 등록된 결제입니다."),
    NOT_RETRYABLE(HttpStatus.CONFLICT, "재실행할 수 없는 상태입니다.");

    private final HttpStatus status;
    private final String message;

    SettleErrorCode(HttpStatus status, String message) {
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
