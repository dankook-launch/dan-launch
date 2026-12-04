package kr.ac.dankook.launch.wallet;

import kr.ac.dankook.launch.common.code.RequestAction;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.IdempotencyService;
import org.springframework.stereotype.Service;

@Service
public class ChargeFacade {
  private final ChargeTxService tx;
  private final IdempotencyService keys;
  public ChargeFacade(ChargeTxService tx,IdempotencyService keys) { this.tx=tx; this.keys=keys; }
  public ChargeTxService.ChargeResult charge(long memberId,long amount,String key) {
    try { return tx.charge(memberId,amount,key); }
    catch(BusinessException e) {
      if(e.code()!=CommonErrorCode.REQUEST_KEY_MISMATCH && e.code()!=CommonErrorCode.REQUEST_IN_PROGRESS) {
        try { keys.recordFailure(key,memberId,RequestAction.CHARGE,e.code().name()); }
        catch(RuntimeException recordingFailure) { e.addSuppressed(recordingFailure); }
      }
      throw e;
    }
  }
}
