package kr.ac.dankook.launch.common.port;

import java.util.*;
import kr.ac.dankook.launch.common.code.*;

public interface TeamAuthorization {
  void requireActiveMember(long memberId, long teamId); // 아니면 BusinessException(FORBIDDEN)

  void requireLeader(long memberId, long teamId); // ACTIVE LEADER 아니면 FORBIDDEN

  long requireProjectMember(
      long memberId, long projectId); // 프로젝트 소속 팀의 ACTIVE 팀원 확인, teamId 반환 (프로젝트 없으면 NOT_FOUND)

  long requireProjectLeader(
      long memberId, long projectId); // 프로젝트 소속 팀의 ACTIVE LEADER 확인, teamId 반환

  long currentLeaderOf(long teamId); // 현재 ACTIVE LEADER 의 member_id (정산 수령인 결정용)

  boolean isActiveMember(long memberId, long teamId); // 화면 표시 분기용 (예외 없음)

  Optional<String> roleInProject(
      long memberId, long projectId); // "LEADER"|"MEMBER"|empty — 응답의 myRole 필드용
}
