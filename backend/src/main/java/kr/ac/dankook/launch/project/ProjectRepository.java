package kr.ac.dankook.launch.project;

import java.sql.*;
import java.time.*;
import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Repository;

@Repository
public class ProjectRepository {
  private final NamedParameterJdbcTemplate jdbc;

  public ProjectRepository(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public record Row(
      long projectId,
      long teamId,
      String teamName,
      String status,
      ProjectForm form,
      Long confirmedAmount,
      OffsetDateTime judgedAt,
      OffsetDateTime releasedAt,
      String releaseUrl) {}

  static ProjectForm form(ResultSet rs) throws SQLException {
    return new ProjectForm(
        rs.getString("name"),
        rs.getString("tagline"),
        rs.getString("category"),
        rs.getString("image_url"),
        rs.getString("video_url"),
        rs.getString("demo_url"),
        rs.getString("problem_description"),
        rs.getString("progress_stage"),
        rs.getLong("goal_amount"),
        rs.getObject("start_at", OffsetDateTime.class),
        rs.getObject("end_at", OffsetDateTime.class),
        rs.getObject("release_due_date", LocalDate.class),
        rs.getString("benefit_policy"));
  }

  public Row get(long id, boolean lock) {
    return jdbc
        .query(
            "SELECT p.*,t.name AS team_name FROM project p JOIN team t USING(team_id) WHERE"
                + " project_id=:id"
                + (lock ? " FOR UPDATE OF p" : ""),
            Map.of("id", id),
            (rs, n) ->
                new Row(
                    id,
                    rs.getLong("team_id"),
                    rs.getString("team_name"),
                    rs.getString("status"),
                    form(rs),
                    rs.getObject("confirmed_amount", Long.class),
                    rs.getObject("judged_at", OffsetDateTime.class),
                    rs.getObject("released_at", OffsetDateTime.class),
                    rs.getString("release_url")))
        .stream()
        .findFirst()
        .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
  }

  public long teamOf(long project) {
    return jdbc
        .query(
            "SELECT team_id FROM project WHERE project_id=:id",
            Map.of("id", project),
            (rs, n) -> rs.getLong(1))
        .stream()
        .findFirst()
        .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
  }

  public record Summary(
      long projectId,
      String name,
      String category,
      String status,
      long goalAmount,
      OffsetDateTime startAt,
      OffsetDateTime endAt) {}

  public List<Summary> list(long team) {
    return jdbc.query(
        "SELECT project_id,name,category,status,goal_amount,start_at,end_at FROM project WHERE"
            + " team_id=:id ORDER BY project_id DESC",
        Map.of("id", team),
        (rs, n) ->
            new Summary(
                rs.getLong(1),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                rs.getLong(5),
                rs.getObject(6, OffsetDateTime.class),
                rs.getObject(7, OffsetDateTime.class)));
  }

  static MapSqlParameterSource params(ProjectForm f) {
    return new MapSqlParameterSource()
        .addValue("name", f.name())
        .addValue("tagline", f.tagline())
        .addValue("category", f.category())
        .addValue("imageUrl", f.imageUrl())
        .addValue("videoUrl", f.videoUrl())
        .addValue("demoUrl", f.demoUrl())
        .addValue("problemDescription", f.problemDescription())
        .addValue("progressStage", f.progressStage())
        .addValue("goalAmount", f.goalAmount())
        .addValue("startAt", f.startAt())
        .addValue("endAt", f.endAt())
        .addValue("releaseDueDate", f.releaseDueDate())
        .addValue("benefitPolicy", f.benefitPolicy());
  }

  public long create(long team, ProjectForm f) {
    return jdbc.queryForObject(
        """
        INSERT INTO project(team_id,name,tagline,category,image_url,video_url,demo_url,problem_description,progress_stage,goal_amount,start_at,end_at,release_due_date,benefit_policy)
        VALUES (:team,:name,:tagline,:category,:imageUrl,:videoUrl,:demoUrl,:problemDescription,:progressStage,:goalAmount,:startAt,:endAt,:releaseDueDate,:benefitPolicy) RETURNING project_id
        """,
        params(f).addValue("team", team),
        Long.class);
  }

  public void update(long id, ProjectForm f) {
    jdbc.update(
        """
        UPDATE project SET name=:name,tagline=:tagline,category=:category,image_url=:imageUrl,video_url=:videoUrl,demo_url=:demoUrl,problem_description=:problemDescription,progress_stage=:progressStage,goal_amount=:goalAmount,start_at=:startAt,end_at=:endAt,release_due_date=:releaseDueDate,benefit_policy=:benefitPolicy WHERE project_id=:id
        """,
        params(f).addValue("id", id));
  }

  public long benefitCount(long id) {
    return jdbc.queryForObject(
        "SELECT count(*) FROM benefit WHERE project_id=:id", Map.of("id", id), Long.class);
  }

  public Optional<Long> registration(long id) {
    return jdbc
        .query(
            "SELECT payment_id FROM payment WHERE project_id=:id AND type='REG_FEE'",
            Map.of("id", id),
            (rs, n) -> rs.getLong(1))
        .stream()
        .findFirst();
  }

  public void status(long id, String status) {
    jdbc.update(
        "UPDATE project SET status=:status WHERE project_id=:id",
        Map.of("id", id, "status", status));
  }
}
