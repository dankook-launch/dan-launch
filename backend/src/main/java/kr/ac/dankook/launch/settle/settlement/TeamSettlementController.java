package kr.ac.dankook.launch.settle.settlement;

import io.swagger.v3.oas.annotations.Operation;
import kr.ac.dankook.launch.common.security.LoginMember;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/manage/projects/{projectId}/settlement")
public class TeamSettlementController {
    private final TeamSettlementQueryService queries;
    public TeamSettlementController(TeamSettlementQueryService queries) { this.queries = queries; }

    @GetMapping
    @Operation(summary = "[D-05~06] 팀의 펀딩 결과·정산·환불 진행 조회")
    public TeamSettlementQueryService.SettlementView get(@AuthenticationPrincipal LoginMember member,
                                                        @PathVariable long projectId) {
        return queries.get(member.memberId(), projectId);
    }
}
