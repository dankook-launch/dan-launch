package kr.ac.dankook.launch.common.port.temp;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.port.*;
import org.springframework.stereotype.Service;

/** Remove when the owning role merges its implementation. No mock financial success. */
@Service
public class TemporaryRefundService implements RefundService {
  public long refundImmediately(long paymentId, RefundReason reason) {
    throw new UnsupportedOperationException("RefundService is not implemented yet");
  }
}
