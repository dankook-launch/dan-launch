package kr.ac.dankook.launch.settle.refund;

import kr.ac.dankook.launch.common.code.PaymentType;

/** 원결제 회원과 후원 경유 프로젝트를 보존한다. 반환 대상은 현재 팀 대표가 아니다. */
record RefundPayment(long paymentId, long memberId, PaymentType type, long amount,
                     Long projectIdResolved, Long pledgeId) {
}
