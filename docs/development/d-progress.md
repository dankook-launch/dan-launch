# D 작업 진행 기록

## 2026-12-09 — D 최종 인계·동일 조건 공간·로컬 운영 검증

최신 main `b0acaae`에서 `chore/D-final-handoff`를 분기했다. 사용자가 로컬 운영용 Docker를 완료 범위로 지정했다. AGENTS의 D 소유 7개 테이블, Q3/실제 A/demo 완료 상태, D.10 및 요구사항별 API·UI·테스트·원고 인계를 동기화했다. 과거 계획은 archive에 보존했으며 아래 기록의 A/Q3 대기와 미병합 표현은 당시 상태다.

- 전체 20테이블 동일 조건 합성 적재: 초기 41.828MiB / 1년 81.156MiB / 3년 159.719MiB. 가정 기반 미래 규모·초기 실측 보정 모델·과거 다른 fixture 합계를 구분했다.
- 전용 `dan-launch-d-ops` 운영 스택(18081): 제한 앱/owner/backup/monitor 역할, KST 자정 백업 cron, 분 단위 감시·14일 JSONL 유지. 실제 cron 백업과 연속 감시 2표본 확인.
- 공통 권한 누락 2개 수정: reward_batch INSERT, 팀 행 잠금용 UPDATE(team_id). table-wide team UPDATE와 reward_batch UPDATE/DELETE는 거부. 실제 API Q3 저장/재요청 및 SQL 권한 확인.
- 새 DB 복원·권한 재적용·앱 전환 후 동일 Q3 결과 유지, 실제 충전, IC-1~4 0, 원본 보존 등 19체크 통과. 최초 실패와 후속 파일 접근 범위 재검증을 별도 보존.
- 실제 60초 스케줄러 지연: 1개 최대 57.764초, 50개 57.825초, 120개+70초 잠금 182.500초. 합성 후원 0건, 3개 환경이 호스트 공유. SLA/전체 API 부하 검증으로 확대하지 않는다.
- 기존 main의 backend 173·frontend 9·전체 시연 242.3초는 이전 기록이다. 이번 작업에서는 새 운영/API/복구/공간/지연 검증을 실행했다. Java·프론트 기능 소스와 마이그레이션 변경은 없다.

[D 최종 인계](d-final-handoff.md), [물리 설계 11장](../physical-design/11-local-operations.md), [운영 실행서](../../ops/runtime/README.md)에 재현법·근거·한계를 정리했다. 외부 서버·장기 운영 관측은 완료 범위 밖이며 GitHub push/PR/CI/merge는 별도다. #8/#12/#16/#20은 닫지 않았다.

## 2026-12-08 — demo 및 전체 연속 시연 보완

사용자 지시로 다른 팀원에게 요청하기 전에 DemoDataLoader/DemoFaultInjector를 구현했다. 실제 업무 서비스로 8회원·2팀·8프로젝트를 준비하고, 일반 프로필 비활성/재기동 보존/환불 실패와 재시도를 검증했다. 단일 서버의 1~17단계 연속 브라우저 시연 1건(242.3초)이 통과했다. [실행서](demo-runbook.md)와 [잔여 점검](a-remaining-work-audit.md)을 참조한다. Q3 두 테이블 실측·20테이블 취합·8장 TS 근거도 갱신했다. 이 변경의 main 반영과 PR #29 병합은 각각 CI·팀 공유 확인 후 진행한다.

## 2026-12-08 — 사용자 지시로 Q3 선행 구현

C 입력 바인딩 포트/V301과 D 결과 테이블/V401·일괄 코드 API/UI를 구현했다. 현재 권한 재검사, savepoint 실패 저장, 동일 입력 복구, sessionStorage 새로고침 복구를 연결했다. 상세는 [Q3 구현 기록](q3-implementation.md). 백엔드 전체 회귀와 실제 브라우저 응답 유실→새로고침→동일 키 재시도·새 키 건너뛰기·실패 메일 재발송을 통과했다. PR #40은 main에 병합되어 있다. PR #29 전체 17단계 시연은 Q3 병합 후 계속한다. 이 기록은 C/D 팀원의 별도 승인이나 전체 #15/#16 완료를 뜻하지 않는다.


## 2026-12-08 — A 연동 리뷰 지적 수정

A 후속 브랜치에서 PR #40의 `587953f`에 최신 main `b7a4626`을 통합하고 두 문서 충돌의 양쪽 기록을 보존했다. 계약 테스트에 실제 A 관리 프레임이 요구하는 ProjectManage fixture를 추가했다. live 테스트는 기존 고정 ID/A 부재 503 기대를 제거하고 `e2e/reward-access.spec.ts`의 실제 403 검증 3개를 재사용한다. API/브라우저는 Playwright의 baseURL을 함께 사용한다.

D 설정의 계약 6개 + 실제 권한 3개 = 9개 통과, frontend build/lint·단위 테스트 9개 통과. PR #40을 main에 대신 병합하지 않고 D 브랜치 대상 수정 PR로 제공한다. Q3는 C/D 추가 답변이 없어 합의 대기를 유지한다.

## 2026-12-05 — PR #38 → #39 순차 머지 및 리워드 UI

사용자 요청에 따라 #38의 push/PR backend·frontend CI SUCCESS를 확인하고 `cc9a595`로 squash merge했다. #39는 부모 #38 커밋을 제외한 조회·CSV 커밋만 최신 main에 rebase했다. 재배치 head `035d16d`는 이전 head와 파일 내용이 같으며 새 push/PR CI 4개가 모두 SUCCESS인 뒤 `6a53075`로 squash merge했다. 두 PR은 자동 종료 참조 없이 통합했고 #16/#20은 OPEN을 재확인했다.

main `6a53075`에서 `feat/D-reward-ui`를 분기했다. 공통 API·DTO·스키마·request_key·공용 UI를 변경하지 않고 기존 `/manage/projects/:projectId/rewards` 경로에 다음 기능을 연결했다.

- 혜택 그룹별 전체/미지급 집계, 상태 필터, 후원자/코드/발송 횟수, CSV 내려받기. CSV는 현재 필터와 무관한 그룹 전체 유효 대상임을 안내한다.
- 개별 EMAIL 코드·메모 입력, DIRECT 완료 확인, 수정과 선택 재발송, 실패 재발송, 선택한 미지급 대상의 외부 지급 완료. 최초 코드 입력은 인라인 대신 수정과 같은 모달을 사용한다.
- ONGOING 읽기 전용, 성공 이후 지급 가능, 빈 대상 및 조회/CSV/변경 오류 표시. 변경 결과 성공·실패 모두 재조회하며 변경 요청을 자동 재전송하지 않는다. 그룹/필터 변경 시 선택을 초기화하고 권한 조회 실패 시 기존 개인정보를 숨긴다.
- 프론트 build/lint 및 전체 백엔드 **125개 통과(실패·오류·스킵 0)**. Chromium **계약 응답 6개**와 **실제 로그인/API 503 차단 1개** 통과. PC 화면을 직접 확인했고 근거 이미지를 저장했다.
- 초기 계약 테스트는 API 가로채기가 Vite 모듈 경로까지 포함한 문제와 완료 버튼/상태의 동일 문구를 잘못 기다린 문제로 실패했다. 테스트 범위·대기 조건을 수정한 최종 실행이 6/6이다. 제품 결함이나 실제 A 정상 연동 통과로 해석하지 않는다.

실제 A TeamAuthorization 및 ProjectManageHeader/useProjectManage 공개 export는 여전히 없다. 정상 화면/지급 동작은 가로챈 API 응답 기반이며 운영 A 연동·팀원 변경 경합·B 내 후원 브라우저·전체 시연은 미검증이다. 실제 서버에서는 A 부재의 503 차단만 확인했다. Q3는 A/C 협의 대기이며 코드 자동 일괄 배정/전체 TS-10은 남겨둔다. 신규 UI 작업은 로컬 커밋으로 보관하며 새 PR은 아직 만들지 않았다.

근거: [리워드 UI 구현·검증](../physical-design/d-reward-ui.md), [실행 기록](../physical-design/evidence/d-reward-ui-verification.txt). 다음 작업은 A 구현 후 실제 팀 권한/정상 지급 UI 연결, Q3 합의 후 코드 일괄 배정, demo·전체 시연 및 공간/운영 자료 취합이다.

## 2026-12-08 — A 담당의 복구 후 정산 연동 검증

A 담당이 `ops/tests/backup-restore-rehearsal.py`의 과거 A 부재 503 전제를 실제 팀/회원/대표 위임 API로 교체했다. 복구 DB에서 대표 위임 후 현재 대표에게 순액 940원, 플랫폼에 수수료 60원을 지급하고 재시도 409·FEE/PAYOUT 각 1건을 확인한다. 원본 대표·정산·회원 잔액·환불 상태 보존 및 IC-1~4 0건도 검사한다. 자세한 최종 결과는 [운영 보고서 8.11](../physical-design/08-operations.md#811-a-연동-복구-정산-재개-2026-12-08)에 기록한다.

프로젝트/판정/중단 상태는 테스트 SQL이며 전체 A 심사·자동 시작·마감 시연은 아니다. 기존 보고서와 PDF는 당시 결과를 보존한다. 운영 역할 전환·전체 시연·Q3는 별도이며 #20 전체 완료를 뜻하지 않는다.

## 2026-12-05 — 리워드 정책 확정 및 그룹·목록·CSV

사용자가 Q1·Q2 권고안을 승인하고 공통 계약 변경 없이 조회·CSV부터 구현하도록 요청했다. PR #38은 착수 시 OPEN이므로 head `a54002d`에서 `feat/D-reward-queries-csv`를 분기했다. #38을 임의 머지하지 않았으며 이 작업은 그 뒤에 적용한다. main은 `403f363`이다.

- [정책 문서](d-reward-policy.md): Q1 조회/지급 권한 분리, 실패·반려 빈 대상, Q2 assigned/skipped/leftoverCodes 정의와 정렬을 확정했다. 역할 설계서 D.3.5·TS-10 및 실행계획에 반영했다.
- [Q3 A/C 협의안](d-reward-q3-proposal.md): 헤더·action·입력 비교·최초 집계 저장·실패 키 처리·추가 migration·보고서 영향을 별도 정리했다. D 승인 방향과 팀 협의 완료를 구분하며 공통 코드·request_key·새 테이블·코드 bulk API는 변경하지 않았다. 외부 메시지를 보내지 않았다.
- GET rewards/groups, rewards, rewards.csv 구현. ONGOING은 읽기 전용, SUCCEEDED/RELEASED만 rewardEnabled=true, 실패·반려·시작 전은 빈 대상. 유효 대상은 PAID+GRANTED이며 그룹 집계·상태 필터·후원일/ID 정렬을 적용한다.
- CSV는 UTF-8 BOM·명세 열/파일명·CRLF·인용 처리·수식 방어를 제공한다. minAmount 누락/잘못된 필터는 400, 비소속은 403, 없는 프로젝트는 404, A 포트 부재는 503이다.
- 전체 백엔드 **125개 통과(실패·오류·스킵 0)**, 프론트 build/lint 통과. 신규 8개에서 상태별 조회·실패 환불 전후·필터/집계·로그 중복 방지·CSV 형식·권한을 검증했다. 실제 B/C/D 금융 시나리오마다 IC-1~IC-4 0행이다.
- 실제 A 권한·팀원 변경 경합·UI/브라우저는 미검증. 기존 합성 데이터 EXPLAIN은 이번 SQL 성능 결과가 아니다. Q3와 코드 자동 일괄 배정·전체 TS-10도 미구현이다.

근거: [조회·CSV 설계/검증](../physical-design/d-reward-queries-csv.md), [실행 기록](../physical-design/evidence/d-reward-query-verification.txt). 새 작업은 로컬 커밋으로 남기며 #16/#20은 종료하지 않는다. 다음 작업은 조회 API에 UI-08 연결, A/C의 Q3 협의 후 코드 배정 API 구현이며 실제 A 통합·demo·전체 시연·공간/운영 취합도 남아 있다.

## 2026-12-05 — PR #37 머지·선택 외부 지급 및 B 내 후원 API 연계

PR #37 head `92f94ca`의 push/PR backend·frontend CI 모두 SUCCESS, CLEAN, 자동 종료 참조 없음을 확인한 뒤 squash merge했다. merge commit `403f363`에서 `feat/D-bulk-direct-rewards`를 분기했다. #16/#20은 OPEN으로 유지한다.

### 최신 A 진행 상황

main의 team/project 백엔드는 package-info만 있으며 TeamAuthorization 구현·ProjectManageHeader/useProjectManage/useReleaseMutation은 여전히 없다. A #5/#9/#13/#17은 OPEN, 열린 PR은 C #29만 확인됐다. 실제 A 권한/팀원 변경·대표 위임·반려·출시 연결은 대기한다.

### 이번 작업·검증

- POST `/api/manage/projects/{projectId}/rewards/bulk-direct` 추가. 명시한 pledgeIds의 GRANTED 혜택을 DIRECT_DONE으로 기록하고 `{done, skipped}`를 반환한다. 기존 EMAIL/DIRECT 지급은 이력/코드/메모를 유지하며 건너뛴다.
- 목록이 비었거나 null/0/음수/중복 ID이면 400. 팀 권한·프로젝트 성공 상태·모든 대상의 귀속/자격을 확인하고, 한 대상이 잘못되거나 DB 오류가 나면 전체 요청을 롤백한다. A 포트 부재 시 503이다.
- team → project → 모든 pledge(ID 오름차순) → pledge_benefit → delivery 순서로 처리한다. 반대 입력 순서 동시 요청, 개별 EMAIL과 경합, 반복 요청, 두 번째 INSERT 실패 시 앞선 생성 롤백을 검증했다.
- 기존 B `GET /api/me/pledges` 실제 API로 모의 발송 FAILED 코드·코드 수정·재발송 SENT·DIRECT_DONE을 확인했고 다른 회원에게 내역이 노출되지 않는 것을 검증했다. B 소유 코드는 수정하지 않았다.
- 전체 백엔드 **117개 통과(실패·오류·스킵 0)**, 프론트 build/lint 통과. 신규 7개 시나리오 및 기존 A 부재 검증 확장. 실제 B/C/D 금융 서비스를 사용한 테스트마다 IC-1~IC-4 0행이다.
- A 권한은 테스트 전용 구현이며 실제 팀원 변경 경합·브라우저 화면 검증은 아니다. 명시 대상 외부 지급만 구현했고 Q1~Q3의 목록/자동 코드 배정 정책은 그대로 대기한다. 전체 TS-10을 완료 처리하지 않는다.

근거: [선택 외부 지급 설계·검증](../physical-design/d-bulk-direct-rewards.md), [실행 기록](../physical-design/evidence/d-bulk-direct-verification.txt). 신규 작업은 로컬 커밋으로 남기며 외부 이슈 댓글·새 PR은 작성하지 않는다.

남은 작업: 실제 A 권한과 UI-08/브라우저, Q1~Q3 확정 후 목록·그룹·코드 일괄 입력·CSV, demo/전체 E2E·TS-10, 공간 취합·운영 보고서. B 코드 표시의 API 연결은 이번에 검증했지만 브라우저 시연은 미완료다.

## 2026-12-05 — PR #36 머지·A 확인·개별 리워드 API

PR #36 head `46bea98`의 backend/frontend CI SUCCESS·충돌 없음·자동 종료 참조 없음을 확인하고 요청대로 squash merge했다. merge commit `f600c12`에서 `feat/D-reward-delivery`를 분기했다. 작업 종료 시 fetch에서도 origin/main은 같은 커밋이며 #20은 OPEN이다.

### A 진행 상황 확인

A #1은 CLOSED, #5/#9/#13/#17은 OPEN이다. main의 team/project 백엔드는 package-info만 있고 TeamAuthorization 구현과 ProjectManageHeader/useProjectManage/useReleaseMutation 공개 export가 없다. 원격 A는 Phase 0 이후 신규 구현이 확인되지 않았다. 조회 당시 유일한 OPEN PR은 C #29다. 실제 권한·대표 위임·심사 반려·프로젝트 관리/출시 연결은 계속 대기한다.

### 이번 D 작업과 검증

- Q1~Q3의 목록/일괄 정책과 독립적인 POST rewards, PUT rewards/{deliveryId}, POST rewards/{deliveryId}/resend API를 구현했다. 기존 DTO 계약·스키마·공통 코드는 유지했다.
- 팀 소속을 확인하고 team 잠금 후 재확인한다. 성공/출시 프로젝트의 PAID 후원·GRANTED 혜택만 지급하며 정산 완료를 전제로 삼지 않는다. 운영 A 포트가 없으면 세 API 모두 503으로 차단한다.
- EMAIL 모의 발송, DIRECT 완료 기록, 코드/메모 수정 및 선택 재발송을 구현했다. 실제 SMTP는 없다. 실패 주소의 최초 FAILED 이력과 후속 SUCCESS 이력은 별도 차수로 남는다.
- 잠금은 team → project → pledge → pledge_benefit → delivery. 최초 지급은 복합 UNIQUE로 중복을 거부하고 재발송은 delivery 잠금 안에서 차수를 할당한다. DB 로그 실패는 생성/수정까지 롤백한다.
- 전체 백엔드 **110개 통과(실패·오류·스킵 0)**, 프론트 build/lint 통과. 신규 PostgreSQL 테스트 11개에서 동시 중복 생성·재발송, 상태/귀속/권한, 불변 로그, 모의 실패/재발송, 원자성을 확인했다. 실제 B/C/D 금융 서비스를 사용한 신규 시나리오는 각 종료 시 IC-1~IC-4 0행이다.
- 정상 권한 검증은 테스트 전용 A 포트이며 실제 A API 통합은 아니다. 이번 UI 변경/브라우저 실행은 없으며 frontend 검증을 리워드 화면 완료로 해석하지 않는다. 코드 DB 보존만으로 B 화면의 코드 조회(D-10)가 검증된 것은 아니다.

근거: [개별 리워드 설계·검증](../physical-design/d-reward-delivery.md), [실행 기록](../physical-design/evidence/d-reward-delivery-verification.txt). 5단계의 개별 변경 API 항목만 완료 표시했고 #16/#20은 종료하지 않는다. 외부 이슈 댓글·신규 PR은 작성하지 않았으며 이번 변경은 로컬 커밋으로 남긴다.

다음 범위: Q1~Q3 결정 후 목록·그룹·일괄 입력·CSV·UI-08, 실제 A 권한/팀원 변경 연동, B 내 후원 코드 조회 연결, demo/전체 시연 및 A/B/C 공간 합계·운영 보고서 완성.

## 2026-12-04 — PR #35 머지 및 관리자 목록 조회 최적화

PR #35 head `005d214`의 backend/frontend CI SUCCESS·자동 종료 참조 없음·#20 OPEN을 확인하고 요청대로 squash merge했다. 최신 main `9e4ce40`에서 `perf/D-admin-operations-list`를 분기했다. #20은 계속 OPEN이다.

- OperationsQueryService.list의 SQL만 변경: 판정 프로젝트를 judged_at DESC, project_id DESC로 LIMIT/OFFSET한 MATERIALIZED CTE를 만든 뒤 해당 페이지를 후원·결제·목표 미달 환불·정산과 조인/집계한다.
- DTO/API·권한·파라미터 검증·total count·상세 조회·스키마/인덱스는 유지했다. 페이지 대상과 집계는 한 SQL 스냅샷이며 count와 내용 두 SQL 사이의 기존 READ COMMITTED 동작도 유지한다.
- 이전 SQL을 테스트 리소스로 보존, PostgreSQL 회귀 테스트 4개 추가. 모든 DTO/페이지 메타데이터, 동률 정렬, 페이지 중복/누락·큰 offset·빈 페이지, 환불 사유/상태, null 정산·각 정산 상태, 전체 API JSON·권한/입력 오류를 검증했다.
- 전체 백엔드 **99개 통과(실패·오류·스킵 0)**, 프론트 build/lint 통과. API JSON 비교의 LongNode/IntNode 차이는 양쪽을 실제 직렬화 JSON으로 비교하여 해결했다. 운영 조회 결과 차이는 없었다.
- 동일 합성 데이터 초기/1년/3년 규모에서 경계 페이지 **47개 + 빈 DB 3개**의 모든 값/순서가 일치했다. 전후 순서를 번갈아 실행한 EXPLAIN 144회 중 워밍업 제외 120개 시간 샘플을 기록했다.
- 첫 페이지 20건 중간값: 초기 **9.992→4.705ms**, 1년 **17.689→2.574ms**, 3년 **51.042→3.335ms**. 중간·마지막 페이지와 size=100도 이번 측정의 중간값은 감소했다. 초기 100건 페이지 차이는 작아 일반적인 고정 향상률로 해석하지 않는다.
- 새 계획의 첫 페이지 집계 입력은 1,600행(20×80). 작은 규모에서 pledge/payment 전체 순차 스캔과 refund 순차 스캔은 남을 수 있어 모든 테이블이 페이지만큼 읽힌다고 주장하지 않는다.

근거: `docs/physical-design/d-operations-list-optimization.md`, `evidence/d-operations-list-measurement.json`, `evidence/d-operations-list-verification.txt`. 재현: `python3 ops/measurements/d-operations-list.py`.

이번 SQL 전용 fixture는 금융/IC·운영 demo가 아니며 회귀 테스트는 롤백된다. 기존 금융 통합 테스트의 IC 검사는 전체 테스트에 포함되어 통과했다. 실제 A 권한/대표/반려/출시, 리워드, demo/브라우저 전체 시연, p95/TPS·동시 쓰기 부하, 전체 공간 합계/운영 적용은 여전히 미완료다. 새 작업은 로컬 커밋으로 남기며 미완료 이슈를 닫지 않는다.


## 2026-12-04 — PR #34 머지 및 D 물리 설계·실행계획·공간 실측

PR #34의 head `8dc849c`에서 backend/frontend CI 모두 SUCCESS, 자동 종료 참조 없음, #20 OPEN을 확인하고 사용자 요청대로 squash merge했다. merge commit은 `531f9a8`이며 #20은 OPEN으로 유지했다. 이 최신 main에서 `docs/D-physical-design-measurements`를 분기했다.

- D.9의 11개 파일을 준비했다: 기본 릴레이션·유도값·제약·트랜잭션·인덱스·D 공간·통합 공간 취합표·동시성·사용자 뷰·중복 검토·운영. 기존 V1/운영 코드/다른 담당 원고는 변경하지 않았다.
- 6개 테이블 컬럼 정의와 DDL을 현재 migration/실제 PostgreSQL 카탈로그로 대조했다. 19개 릴레이션 교차표에서 C 원장 위임과 A 권한 계약, 미구현 리워드를 구분했다.
- `ops/measurements/d-physical.py`와 `d-fixture.sql`로 일회용 PostgreSQL 16 컨테이너에서 초기/1년/3년 데이터를 적재했다. D 행 수는 공통 14.1의 정확한 1/2/4배이며 FK/CHECK/UNIQUE/트리거는 유지했다.
- 실제 Java JDBC SELECT 9개 + 미구현 리워드 설계 SELECT 2개를 각 규모에서 5회 측정했다. 인덱스 3개는 격리 트랜잭션에서 제거·ROLLBACK하여 비교했다. 총 EXPLAIN ANALYZE 210회. SQL/샘플 시간/대표 전체 계획/버퍼/환경/해시를 JSON에 기록했다.
- D 총 공간은 초기 **16,670,720B(15.898MiB)**, 1년 규모 **32,849,920B(31.328MiB)**, 3년 규모 **65,265,664B(62.242MiB)**. 테이블+인덱스=총 크기를 검증했고 인덱스를 중복 합산하지 않았다. 평균 컬럼 바이트 기반 보정 모델은 사전 예측과 구분했다.
- 작은 정산 테이블은 순차 스캔, 3년 규모에서는 부분 인덱스를 선택했다. 관리자 목록 SQL 중간값은 초기 8.912ms/3년 44.477ms이며 전체 집계 후 페이지 제한 구조가 다음 개선 후보다. 운영 SQL이나 인덱스를 임의 변경하지 않았다.

최종 검증: 3개 규모의 행 수·공간 합·인덱스 합·210개 샘플/중간값·비교 행 수, 실제 Java SQL/DDL·fixture 해시 일치, Python 문법·문서 링크·diff 검사를 통과했다. 근거는 `evidence/d-physical-verification.txt`.

근거: `docs/physical-design/evidence/d-physical-measurement.json`, `04-3-indexes-d.md`, `04-4-disk-d.md`, 재현 절차 `ops/measurements/README.md`.

측정용 SQL 데이터는 **금융 서비스/demo fixture가 아니다**. A/B/C 전체 금융 흐름을 적재하지 않았고 이번 데이터셋의 IC 통과를 주장하지 않는다. VACUUM 후 웜 캐시·순차 SELECT 측정으로 권한/API/동시성/p95/마감 1분 보장·실운영 증가를 검증한 것이 아니다. 기존 95개 백엔드·브라우저 테스트 결과는 앞선 구현 근거이며 이번 문서/측정 변경의 신규 실행 결과로 세지 않는다.

남은 범위:

| 항목 | 상태 |
|---|---|
| #20 전체 공간 합계 | A 6개 테이블 원고/측정 미제공. B의 pledge_benefit 35,508행과 C의 transfer 29,960행 등 비교 조건 차이를 취합표에 명시. 최종 합계·전체 1년/3년 수치는 미확정 |
| #20 운영·원고 완성 | D 초안·실측 준비. 전체 TS 결과·운영 계정/cron·실제 A 정산 복구·최종 문서 편집 인계 남음 |
| 요구사항 번호 대조 | D.9의 SIR-08 상세 문구가 저장소 역할 문서에 없어 최종 요구사항 원문과 대조 필요 |
| 리워드 D-07~10 | 서비스·UI 미구현, Q1~Q3 결정 및 실제 A/B 연결 필요 |
| A 통합·demo·전체 시연 | 기존 대기 유지. 실제 대표/반려/팀 권한/출시 연동은 이번 SQL 측정으로 대체하지 않음 |
| 다음 독립 구현 후보 | 관리자 목록의 페이지 선확정 후 집계 최적화와 기존 결과 동등성 검증. 또는 리워드 확정 정책 부분 구현 |

#20을 닫지 않았고 외부 이슈 댓글은 작성하지 않았다. 새 작업은 로컬 브랜치에서 검증·커밋하며 PR #34 머지와 새 변경 게시를 구분한다.


## 2026-12-04 — 최신 main 기준 남은 범위 및 백업·복구

착수 시 fetch로 확인한 `origin/main`은 `f4e92d6`이다. #23/#31/#32/#33은 모두 main에 통합됐으며, `feat/D-ops-backup-restore`를 이 main에서 분기했다. A의 실제 TeamAuthorization과 ProjectManageHeader/useProjectManage/useReleaseMutation은 아직 없다. #8/#12/#16/#20은 부분 완료 이슈로 유지한다.

| 남은 작업 | 현재 상태·진행 조건 |
|---|---|
| 백업·복구 / D.7·#20 | 이번 단위에서 스크립트·절차·격리 복구 및 환불 재개 검증 완료. 운영 cron 설치·역할 전환·실제 정산 재개는 미검증 |
| D 소유 물리 설계 원고·질의 EXPLAIN·6개 테이블 공간 산정 | A 없이 다음 진행 가능. 측정용 데이터 규모·환경·실측과 예상치를 구분하여 작성 |
| 리워드 D-07~D-10 / #16 | 미구현. Q1~Q3 조회/일괄 입력/재전송 정책 정리가 필요. 확정된 부분은 A 포트 계약 기반으로 개발 가능하나 실제 권한·B 내 후원 연결은 별도 검증 |
| A 연동 / #8·#12·#16 | 심사 반려·원납부자 환불, 실제 대표 위임·지급, 팀 조회 권한, 프로젝트 헤더·마감시각·출시 등록과 정상 브라우저 시연 대기 |
| demo 로더·전체 시연 / #16 | 각 담당 실제 서비스로 만드는 P1~P5와 실패 시연 미완료. A 서비스 없는 상태의 SQL fixture를 완료된 demo로 간주하지 않음 |
| 전체 보고서 / #20 | D 근거는 누적 중. A/B/C 동일 기준 공간 측정·전체 TS 결과 취합, 1년/3년 총계·최종 인계는 미완료 |
| 마감 1분 이내 판정 성능 | 현재 구현·동시성 검증과 별개. 처리량·잠금 대기를 포함한 시간 보장 측정 필요(Q5) |

이번 변경:

- `ops/backup.sh`: custom dump, UTC+무작위 파일명, 0600, 미완성 파일 정리, 성공 후에만 14일 보관 정리. 완성 파일은 기존 파일을 대체하지 않고 원자적으로 공개한다.
- `ops/restore.sh`: 새 DB만 생성·복원하고 앱 SQL 기준 IC 검사. 기존 DB 덮어쓰기·자동 앱 전환 없음.
- `ops/check-integrity.sh`: 앱 IC-1~4 SQL을 같은 읽기 전용 스냅샷에서 실행하고 위반/실패 시 비정상 종료.
- `ops/restore.md`: 실행·cron 설정 예시, 권한 복구의 별도 조건, 환불·정산 재개 절차. 실제 cron 설치·운영 DB 변경 없음.
- `ops/tests/backup-restore-rehearsal.py`: 재현 가능한 일회용 PostgreSQL 16 + 실제 앱 API 검증. SQL은 프로젝트/작업 메타데이터 fixture와 별도 복제 DB의 의도적 손상에만 사용하며 정상 금전 흐름은 실제 B/C/D API다.

격리 리허설 **13개 검증 통과**. DONE/FAILED/PENDING 환불 각 1건과 PENDING 정산을 복구했다. 미처리 환불 2건만 완료, 재실행 0건, 기존 DONE 재실행 409, 원장 중복 없음. 복원 후 새 충전으로 identity 진행을 확인했고 원본 상태·잔액은 유지됐다. IC-1~4는 백업 전·복구 직후·환불 재개 후 모두 0행. 별도 손상 복제 DB에서는 IC-1 위반 1행과 비정상 종료를 확인했다.

로컬 소규모 fixture 실측: 백업 0.100초, 복구+IC 0.191초, 환불 재개 및 중복 방지 확인 0.122초, dump 67,344바이트. 운영 데이터 규모의 복구 목표 시간으로 사용하지 않는다. PostgreSQL 16.16, public 테이블 20개(Flyway 이력 포함). 정산 재개는 A 부재 503·PENDING 보존까지만 검증했다. 운영 계정 분리·cron 장기 실행·전체 서비스 복구는 미검증이다.

현재 브랜치에서 백엔드 `./gradlew test` **95개 통과(실패·스킵 0)**, 프론트 build/lint 통과. UI 변경은 없어 브라우저 전체 시연을 새로 수행하지 않았다.

근거: `docs/physical-design/08-operations.md`, `evidence/d-backup-restore-verification.json`. 다음 독립 단위는 D 물리 설계 원고와 질의/공간 실측이며, 리워드는 Q1~Q3의 기존 결정 목록을 유지한다. 새 PR은 #20 연결만 하며 미완료 이슈를 닫거나 자동 머지하지 않는다.


## 2026-12-04 — 순차 main 통합 기록

사용자가 PR #23 → #31 → #32 → #33 순차 squash merge를 요청했다. 각 PR의 기준을 main으로 맞추고, 머지 직전 최신 main 포함 여부·현재 head의 CI 성공·자동 종료 이슈 참조 없음을 확인한다. 원래 변경 이력은 로컬 backup/d-before-sequential-merge-20261204에 보존했다.

- #23: 기존 head bd5d41a가 최신 main 7998d11을 포함하고 CI가 통과하여 d0c8ae7로 병합했다.
- #31: 환불 배치 변경만 d0c8ae7 위로 재배치했다. 파일 내용 동일, 새 head 378238a의 CI 통과 후 7d3af66으로 병합했다.
- #32: 정산·정합성 변경만 7d3af66 위로 재배치했다. 파일 내용 동일, 새 head 15fb68b의 CI 통과 후 c1d00d8로 병합했다.
- #33: 팀 조회 변경만 c1d00d8 위로 재배치했다. 기존 구현·테스트 내용은 동일하며 이 통합 기록을 추가했다. 최종 CI와 병합 상태는 PR #33의 Checks/merge 기록을 근거로 한다.
- #8/#12/#16/#20은 미완료 이슈로 유지한다. PR 본문과 squash 메시지는 Refs만 사용한다. 기존 미체크 항목을 완료로 바꾸지 않았다.
- 남은 범위: 실제 A 권한·대표 위임 연동, 프로젝트 헤더/마감시각/출시 등록, 리워드·demo·전체 시연·백업/복구. 팀 조회 정상 화면의 계약 테스트와 실제 A 통합 검증은 계속 구분한다.

아래 기록의 OPEN/부모 브랜치 표기는 각 구현 당시 상태다. 이번 순차 통합으로 바뀐 상태는 이 절과 각 PR 기록을 우선한다.

## 2026-12-04 — 최신 A 확인 및 팀 펀딩 결과·정산 조회

`git fetch origin` 재확인: main은 `7998d11`, A Phase 1 #5는 OPEN이다. main의 team은 package-info만 있고 TeamAuthorization 운영 구현과 A의 ProjectManageHeader/useProjectManage/useReleaseMutation 공개 export는 없다. 선행 PR #23/#31/#32도 OPEN이다. 최신 main을 포함한 #32의 `c1cacba`에서 `feat/D-05-team-settlement-view`를 분기했다.

- GET `/api/manage/projects/{projectId}/settlement` 구현. A의 requireProjectMember로 접근을 확인한 뒤 roleInProject로 isLeader를 결정한다. 관리자도 팀 소속 검사를 생략하지 않으며 A 포트 부재 시 BUSY 503으로 데이터를 내보내지 않는다.
- 원문 SettlementView 그대로 정산 금액/요율/수령인/지급일시, 프로젝트 판정/출시 정보, 목표 미달 환불 진행, 프로젝트별 job을 조회한다. 완료된 REFUNDED 후원도 환불 완료 집계에 포함하며 CANCEL/등록비 환불은 제외한다.
- 팀의 `/manage/projects/:projectId/settlement` 화면 연결: 판정 전/반려, 목표·확정액·달성률, 지급 대기/완료/실패, 환불 0건/진행률/실패 안내, 출시 완료 정보·http(s) 링크, 처리 이력·새로고침. 금융 조회 전 실패하면 금액을 렌더링하지 않는다.
- A 공개 컴포넌트를 D에서 대체 구현하지 않았다. 현재는 일반 페이지 제목을 쓰며 프로젝트명/팀명/마감시각 헤더, 출시 등록 폼/버튼은 A export가 들어온 뒤 연결한다. 이미 등록된 출시 정보 조회는 정산 PAID와 독립적이다.
- 백엔드 **95개 통과(실패/스킵 0)**: 새 조회 5개와 A 부재 접근 차단 1개. 실제 B/C/D 금융 서비스와 PostgreSQL 16을 사용하고 A 권한 포트만 테스트 대역이다. 새 금융 테스트마다 IC-1~4 0행.
- 프론트 build/lint 및 jar 빌드 통과. Chromium **6개 통과**: 명세 응답을 사용하는 화면 계약 5개 + 실제 API 로그인/503/금융 데이터 미노출/재시도 1개. 정상 화면 계약 테스트를 실제 A 연동 E2E로 계산하지 않는다.
- 실제 A 팀원 조회/대표 권한/출시 등록과 정상 조회 브라우저 통합은 미검증. #16 전체 완료가 아니며 이슈 자동 종료·PR 머지는 하지 않는다.

근거: `docs/physical-design/d-team-settlement-view.md`. 다음 작업: A 코드 반영 시 실제 포트/헤더/출시 연결, 리워드 Q1~Q3 정책 정리 후 리워드 기능, demo/전체 시연·백업.

협업 규칙 재확인: README 98~102행은 리뷰 승인 필수 아님·CI 후 본인 squash merge 허용이며 공통 설계 문서의 리뷰 필수 문구와 다르다. 미체크 후속 통합 검증은 완료로 표시하지 않는다. 머지 요청 없이 자동 머지하지 않는다.

## 2026-12-04 — 정산 지급·관리자 정합성 검사

브랜치: `feat/D-06-settlement-integrity`. 기준: 환불 배치 `53c5b7d`(PR #31), 최신 main `7998d11`. 선행 PR #23 → #31 뒤에 적용한다.

- 정산 1건별 트랜잭션, PENDING 자동 지급·PENDING/FAILED 관리자 재실행, SETTLE job 구현. 잠금은 team → project → settlement → C Ledger 지갑 ID 순서다. 지급 시점 대표를 A 포트로 확인하고 FEE/PAYOUT을 `moveAll`로 함께 처리한다.
- 확정액·수수료 FLOOR·포함 결제의 프로젝트/후원자/금액/PAID 상태·보관 잔액을 검사한다. 지급 후 보관 잔액 0원, 수령인·paid_at 기록을 함께 확정한다. 업무 실패는 전체 롤백 후 REQUIRES_NEW로 최대 500자 사유를 남기며 늦은 실패는 PAID를 덮어쓰지 않는다.
- A `TeamAuthorization` 구현이 없으면 자동 지급은 대상을 보존하고 건너뛴다. 관리자 재실행은 공통 BUSY 503으로 거부하며 정산/job/원장/잔액을 바꾸지 않는다. 운영용 가짜 대표 조회를 넣지 않았다.
- 관리자 정산 재실행 확인창·완료 비활성화·지급일시·결과 알림, 운영/지갑/수입/정합성 캐시 갱신 구현. `/admin/integrity`는 공통 IC SQL 4개를 단일 SQL 문으로 실행하여 같은 스냅샷에서 정상/위반 행·재검사를 제공한다.
- 스케줄러: 마감 → 환불 → 정산. 자동 지급 완료·두 번째 tick 추가 지급 없음 검증.
- **백엔드 전체 89개 통과(실패/스킵 0), 프론트 build/lint 통과, Chromium 실제 API E2E 1개 통과.** 새 테스트 12개: 정산 8, A 포트 부재 1, 정합성 3. 새 금융 테스트마다 IC-1~IC-4 0행.
- TS-07 180,000원 → 수수료 10,800원/대표 169,200원, 0원 수수료 생략·원 미만 버림, 동시 중복 지급, 대표 위임 잠금 경합, 원장 기록 후 실패 전체 롤백, 실패 재실행/500자 제한, 잘못된 상세 차단, 관리자 역할·CSRF·404·409 검증.
- 지급 성공 테스트는 실제 B/C/D 서비스 + **테스트 전용 A 대표 조회 대역**이다. 대표 위임 경합은 A 명세의 team 잠금 프로토콜을 SQL로 재현했다. 실제 A 대표 위임 API 연동 및 브라우저 지급 성공은 미검증이다.
- 실제 브라우저에서는 정합성 4항목 정상/재검사 및 A 부재 지급 보류(503, 기록·금액 불변)를 확인했다. 전용 DB에서 실제 충전·후원 API를 사용했고 프로젝트 메타데이터·PENDING 정산은 SQL fixture로 준비했다. 전체 시연을 대신하지 않는다.

근거: `docs/physical-design/d-settlement-integrity.md`, `evidence/d-settlement-verification.txt`. 남은 작업은 A 실제 대표/권한 연동, 팀 정산·출시 UI-09, 리워드·demo 로더·전체 시연·백업이다. #8/#12/#16은 연결만 하며 전체 Phase 완료나 자동 종료로 처리하지 않는다.

## 2026-12-04 — Phase 2 환불 배치·관리자 운영

브랜치: `feat/D-03-phase2-refund-batch`. 기준: Phase 1 보강 `bd5d41a`(최신 main 7998d11 포함). PR #23 뒤에 적용하는 별도 작업이다.

- RefundBatchService/Worker/Repository: 목표 미달 PENDING 자동 처리, 프로젝트별 job·환불 건별 트랜잭션, FAILED는 관리자 명시 재실행만 처리.
- 잠금 순서 pledge → refund → C Ledger의 지갑 ID 순. DONE 재확인과 원장 UNIQUE로 중복 지급 방지. 성공 시 원장·잔액·refund DONE·pledge REFUNDED를 함께 확정.
- 업무 롤백 후 REQUIRES_NEW로 시도 횟수·최대 500자 오류를 기록. 늦은 실패 기록은 DONE을 덮어쓰지 않는다. 자동 후보로 뽑힌 후 다른 실행에서 FAILED로 바뀌어도 자동 재시도하지 않는다.
- 관리자 개별/전체 환불 재실행 API 및 판정 프로젝트 목록·환불/정산/작업 이력 조회 API 구현. URL 보안의 ADMIN·CSRF 적용, 완료 환불은 NOT_RETRYABLE 409.
- `/admin/operations` 목록·페이지 이동, 프로젝트 상세 환불/정산/작업 이력 탭, 확인 대화상자·결과 알림·완료 버튼 비활성화 구현. 환불 완료 시 운영 데이터와 현재 사용자 지갑 캐시를 함께 갱신한다.
- ClosingScheduler에 마감 → PENDING 환불을 연결. 정산 지급은 아직 연결하지 않는다.
- 백엔드 전체 77개 통과(실패/스킵 0). 새 배치/운영 통합 8개: TS-08 건별 실패/재실행, TS-09 동시 중복 방지·늦은 실패 보호, 원장 기록 뒤 DB 고장 전체 롤백, 관리자 권한/CSRF/상태, 등록비 제외·트랜잭션 강제, 운영 조회·정산 상세 범위, 스케줄러 순서. 실제 금융 테스트마다 IC-1~IC-4 0행.
- 프론트 build/lint 및 실행 jar 빌드 통과. Chromium E2E와 캡처 근거는 `docs/physical-design/d-phase2-refunds.md` 참조.

남은 작업: 정산 지급·지급 재실행(A currentLeaderOf 필요), 정합성 화면, 리워드, 서비스 기반 demo 로더, 전체 시연, #20 문서/백업. 운영 화면의 정산 탭은 현재 조회만 제공한다. #12 전체 완료로 표시하거나 자동 종료하지 않는다.


## 2026-12-04 — Phase 1 실제 B/C/D 연동

- `origin/main` 7998d11을 `feat/D-01-phase1-closing`에 merge했다. C의 실제 금융 포트와 B 후원·취소 구현을 사용한다.
- 기존 임시 Ledger 예외 가정 테스트를 실제 잔액 부족 롤백 테스트로 변경했다.
- C의 공용 IntegrationTestSupport 위에 D 금융 fixture를 추가했다. A의 미제공 회원/팀/프로젝트만 테스트 SQL로 만들고, 충전·등록비·후원·취소·환불 금전 이동은 실제 서비스로 처리한다. B PledgeTestPorts를 import하지 않는다.
- 새 통합 테스트 5개: 원납부자 등록비 환불/중복, 환불 후 호출자 실패 원장·잔액 롤백, 같은 키 동시 취소 1회 환불·자리 복구, 취소 후 호출자 실패 원장·후원·자리·요청 키 롤백, 실제 B 후원의 잠금 대기 후 D 마감·이후 후원/취소 거부(TS-04).
- TS-04는 DB 종료 시각과 pg_stat_activity의 실제 FOR UPDATE 잠금 대기를 관측한 뒤 진행 중 후원을 커밋한다. 새 금융 테스트마다 IC-1~IC-4 결과 0행을 확인한다.
- **백엔드 전체 69개 통과(실패/스킵 0), 프론트 build/lint 통과.** 프론트 코드 변경 없음. Java 21, PostgreSQL 16, Gradle 8.14.3.
- 남은 A 연동: 반려 심사 API/권한, 대표 위임·지급 시점 대표, 전체 시연. B 기존 테스트의 금융 대역 정리는 B 소유이며 변경하지 않았다.
- B/C 공통 조율 항목: C recordFailure가 오류 코드를 20자로 자르고 B의 PLEDGE_NOT_CANCELABLE은 21자다. 같은 실패 키 replay의 오류 코드 유지 규칙은 별도 협의 필요(이번에 공통 계약/스키마를 변경하지 않음).
- PR #23은 이 결과에 맞춰 갱신하며 `Refs #8` 유지. 자동 종료·머지는 하지 않는다. 다음 구현은 별도 Phase 2 브랜치의 환불 배치·재실행이다.

## 이전 구현 당시 기록 (2026-12-02)


갱신: 2026-12-02. 작업 브랜치: `feat/D-01-phase1-closing`.
착수 기준: fetch로 확인한 `origin/main`의 `5a9c155` (PR #22 머지).

## 현재 결과

**Phase 1 / #8에서 독립적으로 가능한 환불 Bean 교체·마감 판정·대상 생성·스케줄러를 구현하고 로컬 검증했다. 실제 금전 처리 및 A/B 업무 연동은 대기 중이다.**
Phase 0 초안은 PR #22로 main에 반영되어 #4가 닫혔다. 이번 Phase 1 작업은 로컬 브랜치에만 저장하며 원격 이슈 수정·푸시·PR은 하지 않는다. #8 전체 완료를 의미하지 않는다.

| 작업 | 결과 |
|---|---|
| TemporaryRefundService 교체 | 삭제 완료. 실제 RefundServiceImpl Bean 1개 및 MANDATORY 검증 |
| 프로젝트별 마감 | 후보 최대 50개, DB 시각·FOR UPDATE 재확인, PAID 합계·보관 잔액 비교, 확정 금액·상태·시각 저장 |
| 성공 정산 생성 | PENDING 정산·포함 결제 상세, BigDecimal FLOOR 수수료, 상세 합계 불일치 전체 롤백 |
| 실패 환불 등록 | PAID 후원 결제만 PENDING/FUNDING_FAILED, payment별 중복 방지, 후원 0건 처리 |
| 실패 처리 | 프로젝트별 독립 트랜잭션, 롤백 이후 REQUIRES_NEW 실패 job, 다음 프로젝트 계속 처리·다음 주기 재시도 |
| 스케줄러 | 공통 주기 설정 사용, 테스트 프로필 비활성화 확인. 환불·정산 지급 배치는 Phase 2 연결 예정 |
| 보고서 근거 | `docs/physical-design/d-phase1-closing.md`에 SQL·트랜잭션·동시성·검증 한계 기록 |

## 실제 실행한 검증

| 항목 | 결과 및 한계 |
|---|---|
| 백엔드 `bash gradlew test --console=plain` | **26개 통과, 실패·스킵 0**. 기존 PhaseZero 5 + 환불 Mockito 10 + 새 D PostgreSQL 통합 11 |
| 새 PostgreSQL 16 통합 테스트 | 성공 180,000원, 정확한 목표·수수료 버림, 취소/환불 후원 제외, 0건 실패, 마감 전 제외, 중복/동시 판정, FOR SHARE 대기, 잔액 불일치·실패 후 재시도, 상세 불일치 롤백, Bean 단일성·트랜잭션 강제, 실제 UNIQUE 오류, 임시 Ledger 실패 시 호출자까지 롤백 |
| 프론트 `npm run build` | 통과. 기존 의존성 zod의 주석 위치 경고만 발생 |
| 프론트 `npm run lint` | 통과 |
| `git diff --check` | 통과 |
| 실제 지갑 반환 성공·원장 적재·후속 실패 롤백 | **미검증**: C LedgerService가 임시 구현. 기존 Mockito 성공 검증과 구분 |
| 전체 TS-04 | **미검증**: B의 실제 후원·취소 API 없음. SQL로 FOR SHARE와 마감 FOR UPDATE의 경합만 검증 |
| IC-1~IC-4 및 브라우저 시연 | **서비스 통합 미검증**. 기존 PhaseZero 테스트의 초기 데이터 IC 검사는 통과했지만 D SQL fixture는 원장 없이 잔액을 준비하므로 금융 정합성 증거로 사용하지 않음 |
| 스케줄러 1분 이내 판정 성능 | **미검증**: 설정·진입점 구현과 실제 지연 보장은 별개 |

실행 환경: 임시 폴더에 Temurin Java 21.0.13.1 및 Gradle 8.14.3 캐시를 준비하고 Docker Desktop을 시작했다. 시스템 기본 Java는 변경하지 않았다. JDK 경로는 `/tmp/dan-launch-phase1-tooling/java-home.txt`, Gradle 캐시는 `/tmp/dan-launch-phase1-tooling/gradle`에 있다. 임시 경로가 삭제되면 Java 21을 별도로 준비해야 한다.

프론트는 잠금 파일 기준 npm ci 후 기존 Node 25.8.1에서 build/lint를 실행했다. npm이 Vitest의 Node 지원 범위 경고를 출력했으며 이번 프론트 테스트는 실행하지 않았다. UI 코드 변경은 없다.

## 변경 경계와 인계

- 지갑·원장 운영 구현, V1, 빌드·CI, 공통 포트, 프론트 공용 코드를 수정하지 않았다. common 변경은 지침 D.2가 명시한 임시 RefundService 제거뿐이다.
- A/C 공용 Fixtures·IntegrationTestSupport가 없어 D 테스트에 한정한 SQL fixture 및 전용 Testcontainers를 사용했다. 공용 지원이 머지되면 이관한다.
- A/B는 기존 RefundService 포트를 트랜잭션 안에서 호출하면 된다. 선행 권한·상태 검사와 project/review/pledge/benefit 잠금은 호출자 책임이다. 성공적인 금액 반환은 C LedgerService 제공 후 검증해야 한다.
- C 임시 Ledger는 여전히 UnsupportedOperationException을 던진다. 즉시 환불 호출은 전체 롤백되며 실제 성공으로 처리되지 않는다.
- 실패 job 상세 사유는 서비스 로그에 기록한다. V1 job에는 사유 컬럼이 없어 스키마를 임의로 추가하지 않았다.
- CLOSE 완료와 환불·정산 지급 완료는 별개다. 생성된 PENDING 대상은 아직 자동 지급되지 않는다.
- 기존 미추적 `issue-4-update-draft.md`, `phase0-pr-body.md`, `phase1-readiness.md`는 이번 변경에 포함하지 않는다.

## 다음 작업

1. C #7의 실제 Ledger/Wallet 및 테스트 지원이 머지되면 즉시 환불의 원납부자 잔액·원장·중복 지급·호출자 후속 실패 롤백을 실제 DB에서 검증한다.
2. A/B 호출부가 준비되면 반려·취소와 RefundService를 연결하고 전체 TS-04(진행 중 후원 포함, 마감 후 신규 후원·취소 거부)를 검증한다.
3. Phase 2 / #12에서 건별 환불 실행·실패 재실행, 정산 moveAll 지급, 운영 API를 구현하고 스케줄러에 연결한다.
4. 이후 IC-1~IC-4, 통합 시나리오, UI·브라우저 시연을 수행한다. #8은 실제 연동 대기 항목을 구분해 관리한다.

정책 결정은 `d-execution-plan.md` Q1~Q8을 참조한다. 머지 전 common 변경 공유는 README 협업 규칙에 따른다. 사용자 지시 없이 팀 메시지를 보내지 않았다.
