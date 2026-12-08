package kr.ac.dankook.launch.common.port;

import kr.ac.dankook.launch.common.error.BusinessException;

/** C-owned durable input binding for REWARD_BULK; existing three actions are unchanged. */
public interface BoundRequestService {
  /** REQUIRES_NEW, before business locks. A committed PROCESSING row is recoverable under lock. */
  void reserve(String key, long member, String hash);

  /** MANDATORY, first business lock. Caller must recheck current authorization before replay. */
  State lock(String key, long member, String hash);

  /** MANDATORY; only the locked PROCESSING row can become terminal. */
  void succeed(String key, long resultId);

  void fail(String key, BusinessException failure);

  record State(String status, Long resultId, BusinessException failure) {}
}
