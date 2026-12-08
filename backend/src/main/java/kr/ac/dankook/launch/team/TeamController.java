package kr.ac.dankook.launch.team;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import kr.ac.dankook.launch.common.security.LoginMember;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/teams")
@Tag(name = "팀 관리")
public class TeamController {
  private final TeamService service;

  public TeamController(TeamService service) {
    this.service = service;
  }

  public record EmailForm(@NotBlank @Email @Size(max = 100) String email) {}

  public record LeaderForm(@Positive long memberId) {}

  @GetMapping
  @Operation(summary = "[A-02] 내 팀 목록")
  public List<TeamService.TeamSummary> list(@AuthenticationPrincipal LoginMember me) {
    return service.list(me.memberId());
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "[A-02] 팀 생성")
  public Map<String, Long> create(
      @AuthenticationPrincipal LoginMember me, @Valid @RequestBody TeamService.TeamForm form) {
    return Map.of("teamId", service.create(me.memberId(), form));
  }

  @GetMapping("/{teamId}")
  @Operation(summary = "[A-03] 팀 상세와 팀원 이력")
  public TeamService.TeamDetail detail(
      @AuthenticationPrincipal LoginMember me, @PathVariable long teamId) {
    return service.detail(me.memberId(), teamId);
  }

  @PostMapping("/{teamId}/members")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "[A-03] 팀원 추가")
  public void add(
      @AuthenticationPrincipal LoginMember me,
      @PathVariable long teamId,
      @Valid @RequestBody EmailForm form) {
    service.add(me.memberId(), teamId, form.email());
  }

  @PostMapping("/{teamId}/members/{memberId}/remove")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "[A-03] 팀원 내보내기")
  public void remove(
      @AuthenticationPrincipal LoginMember me,
      @PathVariable long teamId,
      @PathVariable long memberId) {
    service.remove(me.memberId(), teamId, memberId);
  }

  @PostMapping("/{teamId}/leader")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "[A-03] 대표 위임")
  public void delegate(
      @AuthenticationPrincipal LoginMember me,
      @PathVariable long teamId,
      @Valid @RequestBody LeaderForm form) {
    service.delegate(me.memberId(), teamId, form.memberId());
  }

  @PostMapping("/{teamId}/leave")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "[A-13] 팀 탈퇴")
  public void leave(@AuthenticationPrincipal LoginMember me, @PathVariable long teamId) {
    service.leave(me.memberId(), teamId);
  }
}
