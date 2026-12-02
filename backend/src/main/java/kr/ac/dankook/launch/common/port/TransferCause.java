package kr.ac.dankook.launch.common.port;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;

public record TransferCause(Long paymentId, Long refundId, Long settlementId) {
  public static TransferCause payment(long id) {
    return new TransferCause(id, null, null);
  }

  public static TransferCause refund(long id) {
    return new TransferCause(null, id, null);
  }

  public static TransferCause settlement(long id) {
    return new TransferCause(null, null, id);
  }
}
