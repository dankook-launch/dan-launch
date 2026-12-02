package kr.ac.dankook.launch.common.port.temp;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;
import kr.ac.dankook.launch.common.port.*;
import org.springframework.stereotype.Service;

/** Remove when the owning role merges its implementation. No mock financial success. */
@Service
public class TemporaryLedgerService implements LedgerService {
  public long move(
      TransferType type, Long fromWalletId, long toWalletId, long amount, TransferCause cause) {
    throw new UnsupportedOperationException("LedgerService is not implemented yet");
  }

  public List<Long> moveAll(List<TransferCommand> commands) {
    throw new UnsupportedOperationException("LedgerService is not implemented yet");
  }
}
