package kr.ac.dankook.launch.settle.reward;

import kr.ac.dankook.launch.common.security.LoginMember;
import kr.ac.dankook.launch.common.web.RequestKeys;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/manage/projects/{projectId}/rewards/bulk")
public class RewardBulkController {
  private final RewardBulkService service;

  public RewardBulkController(RewardBulkService service) {
    this.service = service;
  }

  @PostMapping
  public RewardBulkService.Result assign(
      @AuthenticationPrincipal LoginMember member,
      @PathVariable long projectId,
      @RequestHeader(value = RequestKeys.HEADER, required = false) String key,
      @RequestBody RewardBulkService.Input input) {
    return service.assign(member.memberId(), projectId, key, input);
  }
}
