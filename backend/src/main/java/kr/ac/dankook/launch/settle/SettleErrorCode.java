package kr.ac.dankook.launch.settle;

import kr.ac.dankook.launch.common.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** D 환불·정산·리워드 업무 오류. */
public enum SettleErrorCode implements ErrorCode {
    ALREADY_REFUNDED(HttpStatus.CONFLICT, "이미 환불이 등록된 결제입니다."),
    NOT_RETRYABLE(HttpStatus.CONFLICT, "재실행할 수 없는 상태입니다."),
    REWARD_NOT_ALLOWED(HttpStatus.CONFLICT, "리워드를 지급할 수 없는 상태입니다."),
    ALREADY_DELIVERED(HttpStatus.CONFLICT, "이미 지급된 후원 혜택입니다."),
    NOT_EMAIL_DELIVERY(HttpStatus.CONFLICT, "이메일 지급 건만 재발송할 수 있습니다.");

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
