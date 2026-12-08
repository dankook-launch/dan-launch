package kr.ac.dankook.launch.team;

import java.util.*;
import kr.ac.dankook.launch.common.error.*;
import kr.ac.dankook.launch.common.port.TeamAuthorization;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class TeamAuthorizationService implements TeamAuthorization {
  private final NamedParameterJdbcTemplate jdbc;

  public TeamAuthorizationService(NamedParameterJdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  public Optional<String> role(long member, long team) {
    return jdbc
        .query(
            "SELECT role FROM team_member WHERE team_id=:team AND member_id=:member AND"
                + " status='ACTIVE'",
            Map.of("team", team, "member", member),
            (rs, n) -> rs.getString(1))
        .stream()
        .findFirst();
  }

  public void requireActiveMember(long member, long team) {
    if (role(member, team).isEmpty()) throw new BusinessException(CommonErrorCode.FORBIDDEN);
  }

  public void requireLeader(long member, long team) {
    if (!role(member, team).filter("LEADER"::equals).isPresent())
      throw new BusinessException(CommonErrorCode.FORBIDDEN);
  }

  public boolean isActiveMember(long member, long team) {
    return role(member, team).isPresent();
  }

  private long projectTeam(long project) {
    return jdbc
        .query(
            "SELECT team_id FROM project WHERE project_id=:id",
            Map.of("id", project),
            (rs, n) -> rs.getLong(1))
        .stream()
        .findFirst()
        .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
  }

  public long requireProjectMember(long member, long project) {
    long team = projectTeam(project);
    requireActiveMember(member, team);
    return team;
  }

  public long requireProjectLeader(long member, long project) {
    long team = projectTeam(project);
    requireLeader(member, team);
    return team;
  }

  public Optional<String> roleInProject(long member, long project) {
    var teams =
        jdbc.query(
            "SELECT team_id FROM project WHERE project_id=:id",
            Map.of("id", project),
            (rs, n) -> rs.getLong(1));
    return teams.isEmpty() ? Optional.empty() : role(member, teams.getFirst());
  }

  public long currentLeaderOf(long team) {
    return jdbc
        .query(
            "SELECT member_id FROM team_member WHERE team_id=:id AND role='LEADER' AND"
                + " status='ACTIVE'",
            Map.of("id", team),
            (rs, n) -> rs.getLong(1))
        .stream()
        .findFirst()
        .orElseThrow(() -> new BusinessException(CommonErrorCode.NOT_FOUND));
  }
}
