package kr.ac.dankook.launch.settle.reward;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import kr.ac.dankook.launch.common.security.LoginMember;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/manage/projects/{projectId}/rewards")
public class RewardDeliveryController {
    private final RewardDeliveryService service;
    public RewardDeliveryController(RewardDeliveryService service) { this.service=service; }
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary="[D-08] 개별 리워드 EMAIL 모의 발송 또는 DIRECT 지급 기록")
    public RewardDeliveryViews.Row create(@AuthenticationPrincipal LoginMember member, @PathVariable long projectId,
                                           @Valid @RequestBody RewardDeliveryViews.Create input) {
        return service.create(member.memberId(),projectId,input);
    }
    @PostMapping("/bulk-direct")
    @Operation(summary="[D-09] 선택한 후원 혜택의 외부 지급 완료 일괄 기록")
    public RewardDeliveryViews.BulkDirectResult bulkDirect(@AuthenticationPrincipal LoginMember member,
            @PathVariable long projectId, @Valid @RequestBody RewardDeliveryViews.BulkDirect input) {
        return service.bulkDirect(member.memberId(),projectId,input);
    }
    @PostMapping("/{deliveryId}/resend")
    @Operation(summary="[D-09] EMAIL 리워드 모의 재발송")
    public RewardDeliveryViews.Row resend(@AuthenticationPrincipal LoginMember member, @PathVariable long projectId,
                                          @PathVariable long deliveryId) {
        return service.resend(member.memberId(),projectId,deliveryId);
    }
    @PutMapping("/{deliveryId}")
    @Operation(summary="[D-08~09] 리워드 코드·메모 수정 및 선택 재발송")
    public RewardDeliveryViews.Row edit(@AuthenticationPrincipal LoginMember member, @PathVariable long projectId,
                                        @PathVariable long deliveryId, @Valid @RequestBody RewardDeliveryViews.Edit input) {
        return service.edit(member.memberId(),projectId,deliveryId,input);
    }
}
