package kr.ac.dankook.launch.common.port;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;

public interface PaymentService {
  /**
   * @Transactional(MANDATORY). 유형별 대상 FK 조합 검증 후 INSERT, payment_id 반환. CHARGE: projectId=null,
   * pledgeId=null / PLEDGE: pledgeId만 / REG_FEE: projectId만, amount=10000
   */
  long create(long memberId, PaymentType type, long amount, Long projectId, Long pledgeId);
}
