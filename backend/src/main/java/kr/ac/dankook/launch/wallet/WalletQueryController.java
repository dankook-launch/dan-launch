package kr.ac.dankook.launch.wallet;

import java.time.LocalDate;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import kr.ac.dankook.launch.common.code.TransferType;
import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.common.web.PageResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@Tag(name="지갑 거래 내역·플랫폼 수입")
public class WalletQueryController {
  private final WalletQueries queries;
  public WalletQueryController(WalletQueries queries) {this.queries=queries;}
  @GetMapping("/api/me/wallet/transfers")
  @Operation(summary="[C-06] 내 거래 내역")
  public PageResponse<WalletQueries.TransferView> transfers(@AuthenticationPrincipal LoginMember me,@RequestParam(required=false) TransferType type,@RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
    return queries.transfers(me.memberId(),type,from,to,page,size);
  }
  @GetMapping("/api/admin/revenue")
  @Operation(summary="[C-07] 플랫폼 수입")
  public WalletQueries.RevenueView revenue(@RequestParam(required=false) TransferType type,@RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
    return queries.revenue(type,from,to,page,size);
  }
}
