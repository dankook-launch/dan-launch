# 리워드 그룹·목록·CSV 구현 검증

2026-12-05. 기준 커밋 `a54002d`(PR #38, 착수 시 OPEN), 브랜치 `feat/D-reward-queries-csv`. PR #38 뒤에 적용하는 작업이다. 사용자가 [Q1·Q2 정책](../development/d-reward-policy.md)을 승인했으며 Q3는 [A/C 협의안](../development/d-reward-q3-proposal.md)으로 분리했다. 공통 계약·스키마·요청 키는 변경하지 않았다.

## API 및 SQL

| API | 결과·동작 |
|---|---|
| GET `/api/manage/projects/{projectId}/rewards/groups` | `{rewardEnabled,groups:[{minAmount,name,total,undelivered}]}`. minAmount순, 유효 대상 없는 그룹은 제외 |
| GET `/api/manage/projects/{projectId}/rewards?minAmount=&filter=ALL` | 기존 RewardRow 배열. 후원일·후원 ID순, ALL/UNDELIVERED/SENT/FAILED/DIRECT_DONE 필터 |
| GET `/api/manage/projects/{projectId}/rewards.csv?minAmount=` | 해당 그룹의 모든 유효 대상, UTF-8 BOM·고정 열·첨부 파일명·Cache-Control no-store |

A requireProjectMember가 현재 팀 소속을 확인한다. 관리자도 팀 소속 검사를 거치며 A 포트 부재는 BUSY 503이다. 실제 A 구현은 아직 없어 정상 권한은 테스트 전용 포트로 검증했다. 실제 팀원 변경과 조회의 경합은 미검증이다.

RewardQueryService는 읽기 전용 트랜잭션과 기존 기본 격리 수준을 사용한다. 각 데이터 조회 SQL에 project.status를 포함한다. ONGOING/SUCCEEDED/RELEASED만 PAID 후원·GRANTED 혜택을 읽고, 실패·반려·시작 전은 빈 대상으로 처리한다. 그룹의 rewardEnabled와 집계는 한 SQL 스냅샷에서 산출한다. 그룹 API와 목록 API 두 호출 사이의 동시 변경까지 같은 스냅샷으로 고정하는 계약은 아니다.

목록·CSV는 동일 SQL을 사용하며 CSV는 ALL 필터를 고정한다. email_log는 delivery별 count 서브쿼리로 세어 발송 횟수가 많아도 후원자 행이 중복되지 않는다. 미지급 행의 deliveryId는 null이어야 하므로 D의 RewardRow Java 필드를 Long으로 바꿨다. 기존 지급 API의 숫자 응답과 필드명은 유지한다. 미지급 method/status/code/memo/time은 null, attempts=0이다.

project LEFT JOIN을 사용해 존재하는 프로젝트의 빈 결과와 없는 프로젝트를 구별한다. minAmount는 양수 필수, 없는 금액은 빈 결과, 잘못된 필터/숫자·누락 파라미터는 400이다. 개인정보·코드는 권한을 확인한 뒤 조회한다.

CSV의 이름·이메일·혜택·코드 등 텍스트는 인용하고 따옴표를 이중화하여 쉼표·개행을 보존한다. 수식 시작 문자(공백 뒤 =,+,-,@ 및 선행 탭/개행)는 작은따옴표를 앞에 붙여 내보내고 DB/API 원문은 유지한다. 후원일은 ISO-8601 오프셋 포함 형식, 미지급 지급상태는 UNDELIVERED, null 코드는 빈 셀이다. 빈 대상도 BOM과 헤더를 반환한다.

## 실행 결과와 경계

전체 백엔드 **125개 통과, 실패·오류·스킵 0**. 새 조회/CSV 시나리오 7개 및 A 부재 조회 차단 1개를 추가했다. 프론트 build/lint 통과. 실제 B 후원/취소·C 원장·D 마감/환불/지급을 사용하고 금융 시나리오마다 IC-1~IC-4 0행을 확인한다. 프로젝트/팀 메타데이터는 fixture, A 권한은 테스트 대역이다.

- ONGOING 조회 가능·변경 409, 미지급 null/attempts=0, 읽기로 지급이 생성되지 않음.
- SUCCEEDED/RELEASED의 rewardEnabled, 모든 상태 필터, 후원일 동률 ID 정렬, 재발송 로그가 2건이어도 대상 1건, 그룹 total/undelivered.
- 혜택별 분리·취소 후원/혜택 제외·빈 그룹/존재하지 않는 금액.
- FAILED 프로젝트의 PAID→REFUNDED 전후 모두 빈 대상. DRAFT/IN_REVIEW/APPROVED/REJECTED 빈 결과.
- CSV BOM 바이트·헤더·파일명·한글·따옴표·쉼표·개행·수식 방어·원문 불변.
- GET 3종의 401/403/404, 비소속 관리자 거부, 탈퇴 후 거부, 파라미터 400, A 부재 503.

[실행 근거](evidence/d-reward-query-verification.txt). 이번 테스트는 기능·무결성 검증이며 신규 SQL의 대규모 EXPLAIN/부하 측정은 수행하지 않았다. 이전 합성 데이터의 리워드 설계 SELECT 측정을 이 SQL의 성능 결과로 사용하지 않는다.

남은 작업: 실제 A 통합·UI/브라우저, Q3 협의와 코드 자동 일괄 배정, demo/TS-10/전체 시연, #20 전체 공간·운영 취합. 외부 A/C 메시지 전송이나 이슈 종료는 수행하지 않았다.
