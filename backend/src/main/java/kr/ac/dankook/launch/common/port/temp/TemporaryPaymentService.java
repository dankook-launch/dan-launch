package kr.ac.dankook.launch.common.port.temp;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.port.*;
import org.springframework.stereotype.Service;

/** Remove when the owning role merges its implementation. No mock financial success. */
@Service
public class TemporaryPaymentService implements PaymentService {
  public long create(long memberId, PaymentType type, long amount, Long projectId, Long pledgeId) {
    throw new UnsupportedOperationException("PaymentService is not implemented yet");
  }
}
