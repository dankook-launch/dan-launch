package kr.ac.dankook.launch.settle.integrity;

import java.util.List;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/integrity")
public class IntegrityController {
    private final IntegrityService service;
    public IntegrityController(IntegrityService service) { this.service=service; }
    @GetMapping
    @Operation(summary="[D] IC-1~IC-4 정합성 검사")
    public List<IntegrityService.Check> check() { return service.check(); }
}
