package kr.ac.dankook.launch.wallet;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Digits;
import java.math.BigDecimal;
import kr.ac.dankook.launch.common.port.WalletService;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.common.web.RequestKeys;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/me/wallet")
@Tag(name="지갑")
public class WalletController {
  private final WalletService wallets;
  private final ChargeFacade charges;
  public WalletController(WalletService wallets,ChargeFacade charges) { this.wallets=wallets; this.charges=charges; }
  public record WalletView(long walletId,long balance) {}
  public record ChargeRequest(@NotNull(message="충전 금액을 입력해 주세요.") @Digits(integer=18,fraction=0,message="충전 금액은 정수로 입력해 주세요.") BigDecimal amount) {}
  @GetMapping
  @Operation(summary="[C-01] 내 지갑 조회")
  public WalletView wallet(@AuthenticationPrincipal LoginMember me) {
    long id=wallets.memberWalletId(me.memberId()); return new WalletView(id,wallets.balanceOf(id));
  }
  @PostMapping("/charges")
  @Operation(summary="[C-02, C-05] 지갑 충전")
  public ResponseEntity<ChargeTxService.ChargeResult> charge(@AuthenticationPrincipal LoginMember me,@Valid @RequestBody ChargeRequest request,@RequestHeader(value="Idempotency-Key",required=false) String key) {
    var result=charges.charge(me.memberId(),request.amount().longValueExact(),RequestKeys.require(key));
    return ResponseEntity.status(result.replay()?200:201).body(result);
  }
}
