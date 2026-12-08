package kr.ac.dankook.launch.project;

import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import kr.ac.dankook.launch.common.security.LoginMember;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NoticeService {
  private final org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc;
  private final ProjectRepository repo;
  private final ProjectService projects;
  private final TeamAuthorization auth;

  public NoticeService(
      org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc,
      ProjectRepository repo,
      ProjectService projects,
      TeamAuthorization auth) {
    this.jdbc = jdbc;
    this.repo = repo;
    this.projects = projects;
    this.auth = auth;
  }

  public record Form(@NotBlank @Size(max = 100) String title, @NotBlank String body) {}

  public record Notice(
      long noticeId, String title, String body, OffsetDateTime createdAt, String authorName) {}

  @Transactional
  public long create(long me, long id, Form f) {
    projects.lockForMember(me, id, false);
    return jdbc.queryForObject(
        "INSERT INTO notice(project_id,author_id,title,body,created_at) VALUES"
            + " (:id,:me,:title,:body,clock_timestamp()) RETURNING notice_id",
        Map.of("id", id, "me", me, "title", f.title(), "body", f.body()),
        Long.class);
  }

  public List<Notice> list(LoginMember me, long id) {
    var p = repo.get(id, false);
    boolean visible =
        Set.of("APPROVED", "ONGOING", "SUCCEEDED", "FAILED", "RELEASED").contains(p.status());
    if (!visible
        && (me == null || (!me.isAdmin() && !auth.isActiveMember(me.memberId(), p.teamId()))))
      throw new BusinessException(CommonErrorCode.NOT_FOUND);
    return jdbc.query(
        "SELECT n.notice_id,n.title,n.body,n.created_at,m.name FROM notice n JOIN member m ON"
            + " m.member_id=n.author_id WHERE n.project_id=:id ORDER BY n.created_at"
            + " DESC,n.notice_id DESC",
        Map.of("id", id),
        (rs, n) ->
            new Notice(
                rs.getLong(1),
                rs.getString(2),
                rs.getString(3),
                rs.getObject(4, OffsetDateTime.class),
                rs.getString(5)));
  }
}
