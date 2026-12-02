package kr.ac.dankook.launch.common.port;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;

public interface IdempotencyService {
  /**
   * @Transactional(MANDATORY). 업무 트랜잭션의 첫 문장. 선점 성공 → empty / 처리된 키 → 저장된 결과 / 다른 회원·action →
   * REQUEST_KEY_MISMATCH
   */
  Optional<StoredResult> acquire(String requestKey, long memberId, RequestAction action);

  /**
   * @Transactional(MANDATORY). 업무 트랜잭션의 마지막 문장. status=SUCCEEDED
   */
  void succeed(String requestKey, String resultType, long resultId);

  /**
   * @Transactional(REQUIRES_NEW). 업무 트랜잭션이 BusinessException 으로 롤백된 뒤 호출. status=FAILED,
   * result_type=오류코드
   */
  void recordFailure(String requestKey, long memberId, RequestAction action, String errorCode);

  record StoredResult(String status, String resultType, Long resultId) {
    public boolean succeeded() {
      return "SUCCEEDED".equals(status);
    }
  }
}
