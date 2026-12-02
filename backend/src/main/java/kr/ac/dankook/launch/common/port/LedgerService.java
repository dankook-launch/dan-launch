package kr.ac.dankook.launch.common.port;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;

public interface LedgerService {
  /**
   * @Transactional(MANDATORY). 관련 지갑을 wallet_id 오름차순 FOR UPDATE → 출금 조건부 UPDATE (balance >= amount,
   * 0행이면 BusinessException(INSUFFICIENT_BALANCE)) → 입금 UPDATE → transfer INSERT. CHARGE 는
   * fromWalletId = null. transfer_id 반환
   */
  long move(
      TransferType type, Long fromWalletId, long toWalletId, long amount, TransferCause cause);

  /**
   * @Transactional(MANDATORY). 여러 이동(정산의 FEE+PAYOUT)을 한 번에. 관련 지갑 전체를 먼저 id 오름차순으로 잠근다
   */
  List<Long> moveAll(List<TransferCommand> commands);
}
