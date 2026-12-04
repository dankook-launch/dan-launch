package kr.ac.dankook.launch.settle.settlement;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/settlements")
public class SettlementAdminController {
    private final SettlementService settlements;
    public SettlementAdminController(SettlementService settlements) { this.settlements=settlements; }
    @PostMapping("/{settlementId}/retry")
    @Operation(summary="[D-06] 대기·실패 정산 지급 재실행")
    public SettlementRepository.Result retry(@PathVariable long settlementId) { return settlements.retry(settlementId); }
}
