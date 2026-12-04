package kr.ac.dankook.launch.settle.operations;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import kr.ac.dankook.launch.common.web.PageResponse;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/operations")
@Tag(name = "D 마감·환불·정산 운영 조회")
public class OperationsController {
    private final OperationsQueryService queries;
    public OperationsController(OperationsQueryService queries) { this.queries = queries; }

    @GetMapping
    @Operation(summary = "[D-01~06] 판정된 프로젝트 운영 목록")
    public PageResponse<OperationsQueryService.Row> list(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size) {
        return queries.list(page, size);
    }

    @GetMapping("/projects/{projectId}")
    @Operation(summary = "[D-01~06] 환불·정산·작업 이력 상세")
    public OperationsQueryService.Detail detail(@PathVariable long projectId) { return queries.detail(projectId); }
}
