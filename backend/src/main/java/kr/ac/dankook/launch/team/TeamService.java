package kr.ac.dankook.launch.team;

import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeamService {
  private final NamedParameterJdbcTemplate jdbc;
  private final TeamAuthorizationService auth;

  public TeamService(NamedParameterJdbcTemplate jdbc, TeamAuthorizationService auth) {
    this.jdbc = jdbc;
    this.auth = auth;
  }

  public record TeamForm(
      @NotBlank @Size(max = 50) String name, @Size(max = 500) String description) {}

  public record TeamSummary(
      long teamId, String name, String myRole, long activeMemberCount, long projectCount) {}

  public record Member(
      long memberId,
      String name,
      String email,
      String role,
      String status,
      OffsetDateTime joinedAt,
      OffsetDateTime leftAt) {}

  public record TeamDetail(
      long teamId,
      String name,
      String description,
      LocalDate createdOn,
      String myRole,
      List<Member> members) {}

  @Transactional
  public long create(long me, TeamForm form) {
    long id =
        jdbc.queryForObject(
            "INSERT INTO team(name,description) VALUES (:name,:description) RETURNING team_id",
            new MapSqlParameterSource()
                .addValue("name", form.name())
                .addValue("description", form.description()),
            Long.class);
    jdbc.update(
        "INSERT INTO team_member(team_id,member_id,role) VALUES (:team,:me,'LEADER')",
        Map.of("team", id, "me", me));
    return id;
  }

  public List<TeamSummary> list(long me) {
    return jdbc.query(
        """
        SELECT t.team_id,t.name,tm.role,
         (SELECT count(*) FROM team_member x WHERE x.team_id=t.team_id AND x.status='ACTIVE') AS members,
         (SELECT count(*) FROM project p WHERE p.team_id=t.team_id) AS projects
        FROM team t JOIN team_member tm USING(team_id) WHERE tm.member_id=:me AND tm.status='ACTIVE' ORDER BY t.team_id DESC
        """,
        Map.of("me", me),
        (rs, n) ->
            new TeamSummary(
                rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getLong(5)));
  }

  @Transactional(readOnly = true)
  public TeamDetail detail(long me, long team) {
    auth.requireActiveMember(me, team);
    var members =
        jdbc.query(
            """
            SELECT m.member_id,m.name,m.email,tm.role,tm.status,tm.joined_at,tm.left_at
            FROM team_member tm JOIN member m USING(member_id) WHERE tm.team_id=:team
            ORDER BY CASE tm.status WHEN 'ACTIVE' THEN 0 ELSE 1 END,tm.joined_at,m.member_id
            """,
            Map.of("team", team),
            (rs, n) ->
                new Member(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getObject(6, OffsetDateTime.class),
                    rs.getObject(7, OffsetDateTime.class)));
    return jdbc.queryForObject(
        "SELECT name,description,created_on FROM team WHERE team_id=:team",
        Map.of("team", team),
        (rs, n) ->
            new TeamDetail(
                team,
                rs.getString(1),
                rs.getString(2),
                rs.getObject(3, LocalDate.class),
                auth.role(me, team).orElseThrow(),
                members));
  }

  public void lock(long team) {
    if (jdbc.query(
            "SELECT team_id FROM team WHERE team_id=:id FOR UPDATE",
            Map.of("id", team),
            (rs, n) -> rs.getLong(1))
        .isEmpty()) throw new BusinessException(CommonErrorCode.NOT_FOUND);
  }

  @Transactional
  public void add(long me, long team, String email) {
    lock(team);
    auth.requireLeader(me, team);
    long target =
        jdbc
            .query(
                "SELECT member_id FROM member WHERE email=lower(trim(:email))",
                Map.of("email", email),
                (rs, n) -> rs.getLong(1))
            .stream()
            .findFirst()
            .orElseThrow(() -> new BusinessException(TeamErrorCode.MEMBER_NOT_FOUND));
    if (auth.isActiveMember(target, team))
      throw new BusinessException(TeamErrorCode.ALREADY_ACTIVE_MEMBER);
    jdbc.update(
        "INSERT INTO team_member(team_id,member_id,joined_at) VALUES"
            + " (:team,:target,clock_timestamp())",
        Map.of("team", team, "target", target));
  }

  @Transactional
  public void remove(long me, long team, long target) {
    lock(team);
    auth.requireLeader(me, team);
    if (jdbc.update(
            "UPDATE team_member SET status='LEFT',left_at=clock_timestamp() WHERE team_id=:team AND"
                + " member_id=:target AND status='ACTIVE' AND role='MEMBER'",
            Map.of("team", team, "target", target))
        != 1) throw new BusinessException(TeamErrorCode.INVALID_TARGET);
  }

  @Transactional
  public void delegate(long me, long team, long target) {
    lock(team);
    auth.requireLeader(me, team);
    if (target == me || !auth.role(target, team).filter("MEMBER"::equals).isPresent())
      throw new BusinessException(TeamErrorCode.INVALID_TARGET);
    jdbc.update(
        "UPDATE team_member SET role='MEMBER' WHERE team_id=:team AND member_id=:me AND"
            + " status='ACTIVE' AND role='LEADER'",
        Map.of("team", team, "me", me));
    if (jdbc.update(
            "UPDATE team_member SET role='LEADER' WHERE team_id=:team AND member_id=:target AND"
                + " status='ACTIVE' AND role='MEMBER'",
            Map.of("team", team, "target", target))
        != 1) throw new BusinessException(TeamErrorCode.INVALID_TARGET);
  }

  @Transactional
  public void leave(long me, long team) {
    lock(team);
    auth.requireActiveMember(me, team);
    if (auth.role(me, team).orElseThrow().equals("LEADER"))
      throw new BusinessException(TeamErrorCode.LEADER_MUST_DELEGATE);
    jdbc.update(
        "UPDATE team_member SET status='LEFT',left_at=clock_timestamp() WHERE team_id=:team AND"
            + " member_id=:me AND status='ACTIVE'",
        Map.of("team", team, "me", me));
  }
}
