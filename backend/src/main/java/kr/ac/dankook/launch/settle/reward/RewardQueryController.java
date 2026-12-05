package kr.ac.dankook.launch.settle.reward;

import java.util.List;
import io.swagger.v3.oas.annotations.Operation;
import kr.ac.dankook.launch.common.security.LoginMember;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/manage/projects/{projectId}")
public class RewardQueryController {
    private final RewardQueryService service;
    public RewardQueryController(RewardQueryService service) { this.service=service; }

    @GetMapping("/rewards/groups")
    @Operation(summary="[D-07] 팀 프로젝트의 혜택별 후원자·미지급 집계")
    public RewardQueryService.Groups groups(@AuthenticationPrincipal LoginMember member, @PathVariable long projectId) {
        return service.groups(member.memberId(),projectId);
    }

    @GetMapping("/rewards")
    @Operation(summary="[D-07] 혜택별 유효 후원자 및 지급 상태 조회")
    public List<RewardDeliveryViews.Row> list(@AuthenticationPrincipal LoginMember member, @PathVariable long projectId,
            @RequestParam long minAmount, @RequestParam(defaultValue="ALL") RewardQueryService.Filter filter) {
        return service.list(member.memberId(),projectId,minAmount,filter);
    }

    @GetMapping("/rewards.csv")
    @Operation(summary="[D-09] 혜택별 후원자 CSV 내려받기")
    public ResponseEntity<byte[]> csv(@AuthenticationPrincipal LoginMember member, @PathVariable long projectId,
                                     @RequestParam long minAmount) {
        byte[] csv = service.csv(member.memberId(),projectId,minAmount);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"rewards_"+projectId+"_"+minAmount+".csv\"")
                .cacheControl(CacheControl.noStore()).body(csv);
    }
}
