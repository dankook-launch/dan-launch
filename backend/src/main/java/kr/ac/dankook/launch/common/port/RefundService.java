package kr.ac.dankook.launch.common.port;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;

public interface RefundService {
  /**
   * @Transactional(MANDATORY). refund INSERT(PENDING) → 원결제 유형에 맞는 지갑 사이 REFUND 이동 → refund DONE.
   * PLEDGE 결제: 프로젝트 보관 지갑 → 결제 회원 지갑 / REG_FEE 결제: 플랫폼 지갑 → 원납부자 지갑. 같은 결제에 환불이 이미 있으면
   * BusinessException(ALREADY_REFUNDED). refund_id 반환
   */
  long refundImmediately(long paymentId, RefundReason reason);
}
