# 4.1 트랜잭션 분석 — D

현재 코드와 미구현 코드 일괄 배정 설계를 구분한 교차표다. I=INSERT, R=SELECT, U=UPDATE, (S)=FOR SHARE, (X)=FOR UPDATE. (A)/(C)는 해당 소유 서비스에 위임한 접근이며 D의 직접 쓰기를 뜻하지 않는다. 실제 A 구현이 없는 권한 접근은 예정 계약이다. 물리 삭제 D는 사용하지 않는다.

## 19개 릴레이션 교차표

| 트랜잭션 | member | team | team_member | project | review | notice | benefit | pledge | pledge_benefit | wallet | payment | transfer | request_key | job | refund | settlement | settlement_item | delivery | email_log |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 마감 판정 | — | — | — | R(X) U | — | — | — | R | — | R | R | — | — | I | I(실패) | I(성공) | I(성공) | — | — |
| 즉시 환불 | — | — | — | — | — | — | — | R | — | R(X) U(C) | R | I(C) | — | — | I U | — | — | — | — |
| 목표 미달 환불 | — | — | — | R | — | — | — | R(X) U | — | R(X) U(C) | R | I(C) | — | I U | R(X) U | — | — | — | — |
| 정산 지급 | — | R(X) | R(A) | R(S) | — | — | — | R | — | R(X) U(C) | R | I(C) | — | I U | — | R(X) U | R | — | — |
| 운영 목록·상세 | R | — | — | R | — | — | — | R | — | R | R | R | — | R | R | R | R | — | — |
| 팀 정산 조회 | R | — | R(A) | R | — | — | — | R | — | — | R | — | — | R | R | R | — | — | — |
| 정합성 IC | — | — | — | R | — | — | R | R | R | R | — | R | — | — | — | R | R | — | — |
| 혜택별 그룹·후원자 | R | — | R(A) | R | — | — | R | R | R | — | — | — | — | — | — | — | — | R | R(목록) |
| 개별 지급·수정·재발송 | R | R(S) | R(A) | R(S) | — | — | R | R(X) | R(X) | — | — | — | — | — | — | — | — | R(X) I/U | R I |
| 선택 외부 지급 | R | R(S) | R(A) | R(S) | — | — | R | R(X) | R(X) | — | — | — | — | — | — | — | — | I(충돌 시 보존) | — |
| 코드 일괄 지급(예정) | R | — | R(A) | R | — | — | — | R | R | — | — | — | — | — | — | — | — | R I | I(EMAIL) |
| CSV | R | — | R(A) | R | — | — | R | R | R | — | — | — | — | — | — | — | — | R | R |

즉시 환불에서 pledge 상태·혜택 자리 변경은 호출자 B 취소 트랜잭션이 맡으므로 위 행에는 D 직접 처리만 적었다. 실패 job 기록은 업무 롤백 뒤 별도 트랜잭션이다. 개별·선택 외부 지급과 그룹·목록·CSV는 구현했다. 코드 자동 배정 행은 Q3 협의와 후속 구현에 맞춰 갱신한다. 개별 지급 행의 delivery R(X)는 수정/재발송에 해당하며 최초 생성은 UNIQUE로 충돌을 거부한다. C 통합 교차표 파일은 이번 작업에서 수정하지 않았다.

## 호출·질의·빈도

| 업무 | 호출·주요 WHERE/JOIN/ORDER BY | 빈도·피크 가정 |
|---|---|---|
| 마감 | ClosingScheduler → closeDueProjects; project.status/end_at, ORDER BY end_at/project_id LIMIT 50; PAID pledge.project_id 집계 | fixedDelay 60초 구현. 완료까지의 시간 보장은 별도 측정 |
| 환불 자동 | refund.reason/status → payment.payment_id/pledge_id → pledge.project_id → project.status, 프로젝트 LIMIT 50 | 한 tick의 PENDING 후보, 실제 처리량 미측정 |
| 환불 재실행 | POST /api/admin/refunds/{id}/retry 또는 프로젝트 refunds/retry, refund_id 정렬 | 장애·관리자 요청 기반, 임의 분당 건수 가정 안 함 |
| 정산 | settlement.status='PENDING', settlement_id 정렬 LIMIT 50; 상세 payment_id·pledge_id 대조 | 성공 프로젝트당 지급 1회, 공통 초기/연간 130건 가정 |
| 운영 조회 | GET /api/admin/operations; judged_at IS NOT NULL, 최신순; 상세 project_id 조인 | 관리자 화면 이용량 미측정. 전체 목록 조회 피크 200/분을 관리자 트래픽으로 전용하지 않음 |
| 팀 결과 | GET /api/manage/projects/{id}/settlement; project_id, FUNDING_FAILED 집계, job 시간/ID 최신순 | 팀 화면 이용량 미측정 |
| 개별 리워드 변경 | POST rewards, PUT rewards/{id}, POST rewards/{id}/resend; project_id·pledge_id·min_amount·delivery_id/attempt_no | 개별 요청마다 한 트랜잭션. 공통 연간 delivery 20,000·email_log 21,000은 규모 가정이며 처리량은 미측정 |
| 리워드 그룹·목록 | project 상태와 PAID/GRANTED 조건을 같은 SQL에서 조회, project_id/min_amount/지급 상태 필터, 후원일/ID순 | 구현·기능 검증. 실제 사용 빈도/대규모 성능은 미측정 |
| 코드 일괄(예정) | 미지급 대상에 순차 코드 배정 | Q2 정책 확정, Q3 A/C 협의 후 구현 |
| CSV | 팀 권한 검사 후 목록 SQL을 ALL 필터로 조회 | 사용자 요청 기반, 호출 빈도 미측정 |

## 원자성과 비용

마감은 프로젝트 1건, 환불은 원결제 1건, 정산은 정산 1건을 업무 트랜잭션 경계로 둔다. 목록 API 한 번은 count와 목록 SQL 두 번을 수행하며 detail은 여러 조회로 구성된다. 이번 EXPLAIN의 operations_list는 목록 SQL 하나만 측정했으므로 API 전체 지연으로 읽지 않는다.

[실행계획](04-3-indexes-d.md)은 실제 JDBC SELECT 9개와 리워드 설계 SELECT 2개를 측정했다. 쓰기 트랜잭션·A 권한·C 원장·네트워크 시간은 포함하지 않는다. 금융 원자성·경합 검증은 [동시성 원고](04-5-concurrency-d.md)의 기존 테스트 근거를 따른다.

관리자 목록 후속 변경: main 9e4ce40 이후 프로젝트 페이지를 먼저 선정한 뒤 기존 관계를 조인·집계한다. 교차표의 읽기 대상과 호출 수는 같으며 total count SQL도 그대로다. [전후 비교](d-operations-list-optimization.md)는 동일 데이터에서 목록 SQL 하나의 동등성과 비용을 측정한다.

개별 리워드 변경은 delivery·email_log를 같은 트랜잭션으로 기록하며 금융 잔액은 변경하지 않는다. 모의 실패 결과는 이력으로 커밋하되 DB 기록 오류는 지급/수정까지 롤백한다. [검증 근거](d-reward-delivery.md).

후속 [선택 외부 지급](d-bulk-direct-rewards.md)은 명시한 모든 대상의 자격 확인 후 한 트랜잭션으로 DIRECT_DONE을 기록한다. 모든 pledge를 ID순 잠근 뒤 혜택과 지급을 처리하며 email_log는 쓰지 않는다. 기존 지급은 보존하고 done/skipped로 집계한다. 위의 예정 표기는 코드 자동 배정에 해당하며 이 API와 구분한다.

[그룹·목록·CSV](d-reward-queries-csv.md)도 구현했다. 각 API의 데이터 SQL에 프로젝트 상태를 포함하며 읽기 전용이다. 그룹 상태/집계는 같은 SQL 스냅샷이고 별도 API 호출 간의 스냅샷 일치는 보장하지 않는다. Q3 추가 테이블/공통 계약은 협의 전이므로 교차표에 구현된 릴레이션으로 추가하지 않는다.
