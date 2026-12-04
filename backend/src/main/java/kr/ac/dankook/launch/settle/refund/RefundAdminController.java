package kr.ac.dankook.launch.settle.refund;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@Tag(name = "D 환불 운영")
public class RefundAdminController {
    private final RefundBatchService refunds;
    public RefundAdminController(RefundBatchService refunds) { this.refunds = refunds; }

    @PostMapping("/refunds/{refundId}/retry")
    @Operation(summary = "[D-04] 목표 미달 환불 1건 재실행")
    public RefundBatchService.Result retry(@PathVariable long refundId) { return refunds.retry(refundId); }

    @PostMapping("/operations/projects/{projectId}/refunds/retry")
    @Operation(summary = "[D-04] 프로젝트의 대기·실패 환불 재실행")
    public RefundBatchService.Result retryProject(@PathVariable long projectId) { return refunds.run(projectId, true); }
}
