# 4.5 동시성 제어 - A

READ COMMITTED와 명시적 행 잠금을 사용한다. 글로벌 순서는 request_key → team → project → review/pledge → benefit(금액순) → refund/settlement → wallet(ID순) → transfer다. 해당 업무에서 쓰지 않는 단계는 건너뛰며 역방향 획득하지 않는다.

| 업무 | 실제 잠금 순서 | 경쟁·실패 결과 |
|---|---|---|
| 팀원 변경·대표 위임 | team X → ACTIVE team_member 검사/변경 | 위임/탈퇴가 같은 팀에서 직렬화, 대표 정확히 1명 |
| 프로젝트 수정·심사 요청 | team X → 현재 권한 → project X → review → C wallet | TS-12 두 요청 중 1성공, 등록비/대기심사 각 1건 |
| 관리자 결정 | project X → pending review X → 반려 refund → C wallet | 두 결정 중 1성공, 반려 환불 실패 시 상태·심사·금융 전체 롤백 |
| 모집 시작 | 후보 읽기 → 건별 REQUIRES_NEW project X SKIP LOCKED → C wallet 생성 | 잠긴 후보 건너뛰고 다음 회 재시도, 한 건 실패가 다른 후보를 롤백하지 않음 |
| 소식·출시 | team X → 현재 권한 → project X | 탈퇴/대표 위임 완료 후 쓰기 거부, SUCCEEDED 현 대표만 출시 |
| D 정산과 A 위임 | D team X → project X → settlement → C wallet | 정산 잠금 획득 시점의 대표에게 지급; 완료된 위임 후 새 대표 지급 실제 검증 |

Hikari lock_timeout=5s는 무한 대기를 막는다. 시간 경계는 클라이언트 시간이 아닌 clock_timestamp()다. 모집 시작은 상태를 잠금 후 재검사하여 중복 지갑/전환을 막고 기본 60초 주기로 재시도한다. SKIP LOCKED는 정합성 수단이며 작업 지연이 없다는 보장은 아니다.

근거: `AuthTeamIntegrationTest`의 위임·중복 가입 경쟁, `ProjectReviewIntegrationTest`의 TS-11·TS-12·동시 결정/시작·반려 롤백, `FullLifecycleIntegrationTest`의 마지막 자리 경쟁·시작 잠금/실패 격리·현재 대표 정산·탈퇴 권한 회수. #13 전체 157개 통과와 IC-1~4 0행은 실제 서비스 통합 결과다. 물리 실측 SQL fixture에는 이 정합성 결과를 적용하지 않는다.
