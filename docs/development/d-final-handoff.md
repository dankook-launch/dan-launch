# D 최종 완료 대조·인계

확인일: 2026-12-09. 기능 기준 main `b0acaae7c6db4ff62618fa6d317257bc82fc99fc`, 후속 브랜치 `chore/D-final-handoff`. 사용자가 운영 검증 범위를 **별도 로컬 Docker 환경**으로 지정했다. D 기능과 과제 제출 근거를 아래처럼 연결하며, GitHub 게시·이슈 종료는 별도 절차로 남긴다.

## 1. 요구사항 → 구현 → 검증 → 보고서

API 경로에서 `{id}`는 projectId다. 아래 테스트 이름은 `backend/src/test/java/kr/ac/dankook/launch/` 아래 클래스명이다. 기존 기능 테스트 결과와 이번 운영 실측을 구분한다.

| 요구사항 | 구현/API | 화면·사용 결과 | 검증 근거 | 보고서 |
|---|---|---|---|---|
| D-01 마감 판정 | ClosingService, 60초 fixedDelay 스케줄러, 프로젝트 잠금·유효 후원액 확정 | UI-09 결과, UI-10 운영 목록 | ClosingIntegrationTest, FinancialIntegrationTest TS-04; 이번 1/50/120개 지연 실측 | d-phase1-closing.md, 11-local-operations.md |
| D-02 실패 환불 등록 | 마감 트랜잭션에서 payment별 PENDING/FUNDING_FAILED 생성 | UI-10 환불 대상 | ClosingIntegrationTest; 중복 판정·취소 제외 | d-phase1-closing.md |
| D-03 건별 환불 | RefundBatchService/Worker, 업무 롤백 후 실패 이력 | UI-10 DONE/FAILED·사유 | RefundBatchIntegrationTest TS-08/09, IC-1~4 | d-phase2-refunds.md |
| D-04 환불 재실행 | POST /api/admin/refunds/{refundId}/retry, /api/admin/operations/projects/{id}/refunds/retry | UI-10 개별·전체 재실행 | RefundBatchIntegrationTest, 전체 시연 15단계 | d-phase2-refunds.md, 08-operations.md |
| D-05 정산 생성 | 마감 시 settlement/settlement_item, 6% FLOOR | UI-09 총액·수수료·지급액 | ClosingIntegrationTest, SettlementIntegrationTest TS-07 | d-settlement-integrity.md |
| D-06 정산 지급 | LedgerService.moveAll, 현재 대표 잠금; POST /api/admin/settlements/{settlementId}/retry | UI-09 지급 상태, UI-10 재실행 | SettlementIntegrationTest, 실제 A 대표 위임/복구 정산 기록; 이번 제한 계정 검증 | d-settlement-integrity.md, 08-operations.md, 11-local-operations.md |
| D-07 혜택별 후원자 조회 | GET /api/manage/projects/{id}/rewards/groups 및 /rewards | UI-08 그룹·대상·타팀 차단 | RewardQueryIntegrationTest, reward-access.spec.ts | d-reward-queries-csv.md |
| D-08 지급·수정 | POST /api/manage/projects/{id}/rewards, /rewards/bulk-direct; PUT /rewards/{deliveryId} | UI-08 EMAIL/DIRECT·코드·수정, SMTP 대신 email_log | RewardDeliveryIntegrationTest, 실제 A UI 지급 기록 | d-reward-delivery.md, d-bulk-direct-rewards.md |
| D-09 일괄·CSV·재발송 | POST /rewards/bulk, /rewards/{deliveryId}/resend; GET /rewards.csv | UI-08 Q3 동일 키 복구·미지급 필터·CSV | RewardBulkIntegrationTest, RewardQueryIntegrationTest; Q3 브라우저 기록; 이번 제한 계정 INSERT/복구 후 재요청 | 10-q3-bulk.md, 11-local-operations.md |
| D-10 본인 혜택 조회 | B GET /api/me/pledges에 D delivery 데이터 제공 | B 내 후원에서 코드·지급 상태 확인 | RewardDeliveryIntegrationTest, demo-full.spec.ts 연속 시연 | d-reward-delivery.md, 08-operations.md |

UI-09는 `/manage/projects/:projectId/settlement`, UI-08은 같은 접두어의 `rewards`, UI-10은 `/admin/operations` 및 상세다. `/admin/integrity`는 GET `/api/admin/integrity`로 IC-1~4를 확인한다. 출시 등록은 A 공개 기능을 연결하며 정산 지급·리워드 지급을 출시의 필수 선행 조건으로 만들지 않는다. A-08 반려·B-07 취소는 공개 환불 API를 추가하지 않고 MANDATORY RefundService로 연계한다.

## 2. 완료 기준과 근거 수준

| 범위 | 완료 근거 | 이번 실행 여부·한계 |
|---|---|---|
| A/B/C/D 금융 기능·동시성 | main의 backend 173개 통과, frontend 단위 9개 및 build/lint | 기존 기록. 이번 운영 작업에서 전체 기능 테스트를 재실행한 수치가 아님 |
| 실제 A 권한·UI·Q3 | PR #40/#47/#49, q3-verification.txt, a-restored-settlement-verification.json | 기존 실제 연동 기록. 대역 기반 과거 UI 계약 테스트와 구분 |
| demo 및 전체 시연 | PR #51/#29, demo-verification.json, 단일 서버 1~17단계 242.3초 | 기존 브라우저 시연 기록. 이번 새 UI 시연을 의미하지 않음 |
| 소유·계획·D.10 | AGENTS.md, 실행계획, 원문 D.1/D.9/D.10, 본 추적표 | 이번 갱신. D 7개/전체 20개, Q3 대기 해제 |
| 동일 조건 전체 공간 | all-capacity.json: 초기 41.828 / 1년 81.156 / 3년 159.719MiB | 이번 PostgreSQL 16 합성 적재 실측. 미래 실제 관측·금융 IC 검증 아님 |
| 로컬 운영 역할/복구 | d-local-operations.json: 19개 체크 통과, 제한 백업 계정 dump 복원·전환 후 Q3 replay·충전·IC 0·원본 보존 | 이번 실제 API/DB 검증. 외부 운영 서버·장기 관측 아님 |
| 지속 작업 설치 | 매일 00:00 KST 백업, 매분 모니터링, restart unless-stopped | cron 데몬 백업과 연속 2표본 확인. 실제 자정 경과·14일 연속 운영 관측은 아님 |
| 마감 지연 | d-closing-latency.json: 1/50/120개, 120개는 70초 잠금 | 이번 실제 스케줄러, 합성 후원 0건 프로젝트. 분당 API 트래픽 전체/SLA 보장 아님 |

기존 근거는 `docs/physical-design/evidence/` 및 [demo 실행서](demo-runbook.md), [Q3 구현 기록](q3-implementation.md)에 있다. 운영 세부 결과·실패 후 수정·현재 실행 상태는 [11장](../physical-design/11-local-operations.md)을 따른다.

## 3. 인계와 남은 게시 절차

- 기능 선행 조건인 A 구현·Q3 협의·demo 미구현 대기는 해소됐다. 예전 계획은 [역사적 스냅샷](archive/d-execution-plan-before-20261209.md)에 보존했다.
- 운영 권한 공통 파일 변경: `ops/db-roles.sql` 및 검증 SQL에 reward_batch INSERT와 팀 행 잠금용 UPDATE(team_id)를 반영했다. Java 공통 포트·API·기존 마이그레이션은 변경하지 않았다. C 검토 시 이 두 권한 차이를 확인하면 된다.
- 로컬 실행/중지·증거 재현은 [운영 실행서](../../ops/runtime/README.md)를 따른다. Docker가 켜져 있어야 백업과 감시가 실행된다.
- 원격 push/PR/CI/merge는 이번 작업과 분리한다. #8/#12/#16/#20은 기존 지시에 따라 닫지 않는다. 미완료 체크를 근거 없이 바꾸거나 팀 메시지를 보내지 않는다.
- 장기 운영 관측, 실제 사용자 부하 용량, 외부 서버 이중화·외부 경보 전송은 로컬 과제 완료 범위 밖이다. 원문 “1분마다”는 실행 간격이며 이번 120개 조건 최대 182.500초이므로 “항상 1분 이내 판정”으로 발표하지 않는다.
