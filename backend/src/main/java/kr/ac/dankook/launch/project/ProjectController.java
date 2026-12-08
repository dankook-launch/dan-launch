package kr.ac.dankook.launch.project;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.*;
import kr.ac.dankook.launch.common.security.LoginMember;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@Tag(name = "프로젝트 관리")
public class ProjectController {
  private final ProjectService projects;
  private final ReviewService reviews;
  private final NoticeService notices;

  public ProjectController(ProjectService projects, ReviewService reviews, NoticeService notices) {
    this.projects = projects;
    this.reviews = reviews;
    this.notices = notices;
  }

  @GetMapping("/api/teams/{teamId}/projects")
  @Operation(summary = "[A-04] 팀 프로젝트 목록")
  public List<ProjectRepository.Summary> list(
      @AuthenticationPrincipal LoginMember me, @PathVariable long teamId) {
    return projects.list(me.memberId(), teamId);
  }

  @PostMapping("/api/teams/{teamId}/projects")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "[A-04] 프로젝트 생성")
  public Map<String, Long> create(
      @AuthenticationPrincipal LoginMember me,
      @PathVariable long teamId,
      @Valid @RequestBody ProjectForm form) {
    return Map.of("projectId", projects.create(me.memberId(), teamId, form));
  }

  @GetMapping("/api/manage/projects/{projectId}")
  @Operation(summary = "[A-04] 관리용 프로젝트 조회")
  public ProjectService.Manage get(
      @AuthenticationPrincipal LoginMember me, @PathVariable long projectId) {
    return projects.get(me.memberId(), projectId);
  }

  @PutMapping("/api/manage/projects/{projectId}")
  @Operation(summary = "[A-04] 상태별 프로젝트 수정")
  public ProjectService.Manage update(
      @AuthenticationPrincipal LoginMember me,
      @PathVariable long projectId,
      @Valid @RequestBody ProjectForm form) {
    return projects.update(me.memberId(), projectId, form);
  }

  @PostMapping("/api/manage/projects/{projectId}/review-request")
  @Operation(summary = "[A-05,A-06] 심사 요청과 등록비 납부")
  public ReviewService.Requested request(
      @AuthenticationPrincipal LoginMember me, @PathVariable long projectId) {
    return reviews.request(me.memberId(), projectId);
  }

  @GetMapping("/api/manage/projects/{projectId}/reviews")
  @Operation(summary = "[A-07] 심사 이력")
  public List<ReviewService.History> reviews(
      @AuthenticationPrincipal LoginMember me, @PathVariable long projectId) {
    return reviews.histories(me.memberId(), projectId);
  }

  @PostMapping("/api/manage/projects/{projectId}/notices")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "[A-12] 소식 작성")
  public Map<String, Long> notice(
      @AuthenticationPrincipal LoginMember me,
      @PathVariable long projectId,
      @Valid @RequestBody NoticeService.Form form) {
    return Map.of("noticeId", notices.create(me.memberId(), projectId, form));
  }

  @GetMapping("/api/projects/{projectId}/notices")
  @Operation(summary = "[A-12] 공개 소식 조회")
  public List<NoticeService.Notice> notices(
      @AuthenticationPrincipal LoginMember me, @PathVariable long projectId) {
    return notices.list(me, projectId);
  }

  public record ReleaseForm(@Size(max = 500) String releaseUrl) {}

  @PostMapping("/api/manage/projects/{projectId}/release")
  @Operation(summary = "[A-10] 성공 프로젝트 출시")
  public ProjectService.Release release(
      @AuthenticationPrincipal LoginMember me,
      @PathVariable long projectId,
      @Valid @RequestBody ReleaseForm form) {
    return projects.release(me.memberId(), projectId, form.releaseUrl());
  }
}
