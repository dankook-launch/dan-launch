package kr.ac.dankook.launch.common.port.temp;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.port.*;
import org.springframework.stereotype.Service;

/** Remove when the owning role merges its implementation. No mock financial success. */
@Service
public class TemporaryIdempotencyService implements IdempotencyService {
  public Optional<StoredResult> acquire(String requestKey, long memberId, RequestAction action) {
    throw new UnsupportedOperationException("IdempotencyService is not implemented yet");
  }

  public void succeed(String requestKey, String resultType, long resultId) {
    throw new UnsupportedOperationException("IdempotencyService is not implemented yet");
  }

  public void recordFailure(
      String requestKey, long memberId, RequestAction action, String errorCode) {
    throw new UnsupportedOperationException("IdempotencyService is not implemented yet");
  }
}
