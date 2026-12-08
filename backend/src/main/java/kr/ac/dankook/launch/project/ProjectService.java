package kr.ac.dankook.launch.project;

import jakarta.validation.Validator;
import java.net.URI;
import java.time.*;
import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.team.TeamService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProjectService {
  public static final long REG_FEE = 10000;
  private final org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc;
  private final ProjectRepository repo;
  private final TeamService teams;
  private final TeamAuthorization auth;
  private final Validator validator;

  public ProjectService(
      org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc,
      ProjectRepository repo,
      TeamService teams,
      TeamAuthorization auth,
      Validator validator) {
    this.jdbc = jdbc;
    this.repo = repo;
    this.teams = teams;
    this.auth = auth;
    this.validator = validator;
  }

  public static boolean validUrl(String url) {
    if (url == null) return true;
    try {
      var u = URI.create(url);
      return url.length() <= 500
          && ("http".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme()))
          && u.getHost() != null
          && u.getUserInfo() == null;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  public void validate(ProjectForm f) {
    Map<String, String> errors = new LinkedHashMap<>();
    for (var v : validator.validate(f)) errors.put(v.getPropertyPath().toString(), v.getMessage());
    if (!validUrl(f.imageUrl())) errors.put("imageUrl", "http(s) URL을 입력해 주세요.");
    if (!validUrl(f.videoUrl())) errors.put("videoUrl", "http(s) URL을 입력해 주세요.");
    if (!validUrl(f.demoUrl())) errors.put("demoUrl", "http(s) URL을 입력해 주세요.");
    if (f.startAt() != null && f.endAt() != null) {
      Boolean valid =
          jdbc.queryForObject(
              "SELECT CAST(:end AS timestamptz)>CAST(:start AS timestamptz) AND CAST(:end AS"
                  + " timestamptz)<=CAST(:start AS timestamptz)+interval '1 year'",
              Map.of("start", f.startAt(), "end", f.endAt()),
              Boolean.class);
      if (!Boolean.TRUE.equals(valid)) errors.put("endAt", "종료일은 시작일보다 늦고 1년 이내여야 합니다.");
    }
    if (!errors.isEmpty())
      throw new InputValidationException(CommonErrorCode.INVALID_INPUT, errors);
  }

  public record Manage(
      long projectId,
      long teamId,
      String teamName,
      String myRole,
      String status,
      ProjectForm form,
      List<String> editableFields,
      long benefitCount,
      boolean regFeePaid,
      long regFeeAmount,
      boolean canRequestReview,
      Long confirmedAmount,
      OffsetDateTime judgedAt,
      OffsetDateTime releasedAt,
      String releaseUrl) {}

  public List<ProjectRepository.Summary> list(long me, long team) {
    auth.requireActiveMember(me, team);
    return repo.list(team);
  }

  @Transactional
  public long create(long me, long team, ProjectForm f) {
    teams.lock(team);
    auth.requireActiveMember(me, team);
    validate(f);
    return repo.create(team, f);
  }

  @Transactional(readOnly = true)
  public Manage get(long me, long id) {
    auth.requireProjectMember(me, id);
    return view(me, repo.get(id, false));
  }

  Manage view(long me, ProjectRepository.Row p) {
    String role =
        auth.roleInProject(me, p.projectId())
            .orElseThrow(() -> new BusinessException(CommonErrorCode.FORBIDDEN));
    return new Manage(
        p.projectId(),
        p.teamId(),
        p.teamName(),
        role,
        p.status(),
        p.form(),
        ProjectEditPolicy.editableFields(p.status()),
        repo.benefitCount(p.projectId()),
        repo.registration(p.projectId()).isPresent(),
        REG_FEE,
        p.status().equals("DRAFT") && role.equals("LEADER"),
        p.confirmedAmount(),
        p.judgedAt(),
        p.releasedAt(),
        p.releaseUrl());
  }

  /** All A member writes lock team before project, then recheck live membership. */
  public ProjectRepository.Row lockForMember(long me, long id, boolean leader) {
    long team = repo.teamOf(id);
    teams.lock(team);
    if (leader) auth.requireLeader(me, team);
    else auth.requireActiveMember(me, team);
    return repo.get(id, true);
  }

  @Transactional
  public Manage update(long me, long id, ProjectForm f) {
    var p = lockForMember(me, id, false);
    validate(f);
    var locked =
        ProjectEditPolicy.changed(p.form(), f).stream()
            .filter(k -> !ProjectEditPolicy.editableFields(p.status()).contains(k))
            .toList();
    if (!locked.isEmpty())
      throw new BusinessException(ProjectErrorCode.PROJECT_FIELD_LOCKED, Map.of("fields", locked));
    repo.update(id, f);
    return view(me, repo.get(id, false));
  }

  public record Release(String status, OffsetDateTime releasedAt) {}

  @Transactional
  public Release release(long me, long id, String url) {
    var p = lockForMember(me, id, true);
    if (!p.status().equals("SUCCEEDED")) throw new BusinessException(CommonErrorCode.INVALID_STATE);
    if (!validUrl(url))
      throw new InputValidationException(
          CommonErrorCode.INVALID_INPUT, Map.of("releaseUrl", "http(s) URL을 입력해 주세요."));
    return jdbc.queryForObject(
        "UPDATE project SET status='RELEASED',released_at=clock_timestamp(),release_url=:url WHERE"
            + " project_id=:id RETURNING released_at",
        new org.springframework.jdbc.core.namedparam.MapSqlParameterSource()
            .addValue("id", id)
            .addValue("url", url),
        (rs, n) -> new Release("RELEASED", rs.getObject(1, OffsetDateTime.class)));
  }
}
