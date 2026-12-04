# D 정산 지급·정합성 검사 구현 근거

검증일: 2026-12-04. 기준 main `7998d11`, 선행 PR #23 → #31(`53c5b7d`). 이번 범위는 Phase 2 정산 지급/운영과 Phase 3 정합성 화면이다. A 실제 연동·팀 정산/출시 화면·리워드·demo 로더는 포함하지 않는다.

## 정산 트랜잭션과 잠금

`SettlementService`는 NEVER, `SettlementWorker.pay`는 MANDATORY다. 조정자가 SETTLE job(target 1)을 REQUIRES_NEW로 시작하고 정산 1건을 TransactionTemplate로 처리한다. 업무 예외가 롤백된 뒤 별도 REQUIRES_NEW로 FAILED/last_error를 기록하고 job을 마친다. 다른 지급의 PAID를 늦은 실패 기록이 덮어쓰지 않는다.

1. 정산 ID로 프로젝트·팀 참조를 읽는다. 프로젝트의 팀은 생성 후 변경하지 않는 공통 계약을 따른다.
2. `team FOR UPDATE` → `project FOR SHARE` → `settlement FOR UPDATE` 순서로 잠근다. PAID를 다시 확인하여 이중 지급을 차단한다. 자동 처리는 PENDING만, 수동은 PENDING/FAILED를 처리한다.
3. SUCCEEDED/RELEASED, 확정액 = 정산 총액 = 포함 결제 합계, 수수료 FLOOR, 각 결제의 후원/프로젝트/회원/금액/PAID 상태를 검사한다. 후원 결제의 project_id는 V1에 따라 NULL이며 프로젝트는 pledge를 통해 확인한다.
4. 팀 잠금 안에서 A `currentLeaderOf(teamId)`로 지급 시점 대표를 확정한다. 정산을 먼저 잠근 뒤 새로운 팀 잠금을 잡는 순서 역전을 피한다. A 명세의 대표 위임도 team FOR UPDATE를 사용하므로 위임 커밋 전에는 지급이 기다린다.
5. 보관 지갑 잔액 = 총액을 확인하고 `beforePayout` 후 C `LedgerService.moveAll`을 호출한다. FEE(보관→플랫폼)와 PAYOUT(보관→대표)의 모든 지갑을 C가 ID순으로 잠근다. 수수료 0원이면 FEE 원장은 생성하지 않는다.
6. recipient_member_id/PAID/paid_at을 기록하고 보관 지갑 0원을 확인한다. 어느 단계에서든 실패하면 두 원장·세 지갑·정산 상태가 모두 롤백된다.

중복 방어: 잠금 후 PAID 확인, V1 `UNIQUE(settlement_id,type)`, 상태·원장의 동일 트랜잭션. 자동 후보는 최대 50개이며 FAILED는 관리자 명시 재실행만 한다. 스케줄러는 마감 → 환불 → 정산 순서다. 처리량과 1분 완료 보장은 아직 성능 측정하지 않았다.

## A 포트가 없는 중간 개발 상태

운영에 임시 대표 조회를 넣지 않았다. ObjectProvider로 A 포트 유무를 확인하며 부재 시 자동 지급은 PENDING을 보존하고 로그를 남긴다. 관리자 재실행은 공통 BUSY(503)를 반환하며 job·정산·원장·잔액을 바꾸지 않는다. 존재하지 않는 정산은 404, PAID 재실행은 NOT_RETRYABLE(409)이다.

A 실제 구현이 합쳐지면 `currentLeaderOf`가 동일 트랜잭션에서 현재 대표를 조회하고 팀 위임이 team 잠금 규칙을 지키는지 통합 검증해야 한다. 테스트 전용 대표 조회 대역으로 확인한 지급 성공을 실제 A 연동 완료로 보지 않는다. 현재 A 부재 테스트도 실제 구현 도입 후 명시적 포트 제외 테스트 구성으로 전환해야 한다.

## API·UI

| API | 동작 |
|---|---|
| POST `/api/admin/settlements/{settlementId}/retry` | `{status,lastError}`. ADMIN·CSRF 검사, 확인 후 지급, PAID 409 |
| GET `/api/admin/integrity` | `[{code,title,ok,violations}]`. ADMIN만 조회 |

운영 상세의 정산 탭에 지급 확인창·재실행 버튼·지급일시를 추가했다. PAID는 비활성화하며 성공/실패 결과를 알리고 운영·지갑·플랫폼 수입·정합성 캐시를 갱신한다. `data-testid=settlement-retry`.

`/admin/integrity`는 IC별 정상 0건 또는 불일치 수와 행을 표시하고 재검사를 제공한다. 테스트 SQL과 동일한 네 SQL을 `main/resources/settle/integrity.sql`에 배치한다. 네 질의를 UNION ALL로 한 문장에 묶어 READ COMMITTED에서도 같은 스냅샷으로 검사하며 격리 수준을 바꾸지 않는다. SQL 복제의 변형을 막는 동일성 테스트가 있다. `data-testid=integrity-IC-1`~`integrity-IC-4`.

## 검증 결과

- Java 21, PostgreSQL 16 Testcontainers: 전체 **89개 통과, 실패·스킵 0**. 새 정산 8개, A 부재 1개, 정합성 3개. 기존 77개도 통과.
- 실제 B 후원·C 충전/결제/원장·D 마감/지급을 사용한다. TS-07 60,000원×3 → 총액 180,000원, 수수료 10,800원, 현재 대표 169,200원, 보관 0원, FEE/PAYOUT 각 1건을 확인했다.
- 0원 수수료 원장 생략, 소수 원 버림, 동시 지급 1회, PAID에 대한 늦은 실패 기록 보호, 지급 후 DB 오류로 두 원장·잔액 롤백, 실패 수동 재실행, 잘못된 정산 상세 지급 거부, 자동 스케줄러 순서를 확인했다.
- 대표 위임 테스트는 A 명세의 team 잠금/위임을 테스트 SQL로 재현하고 `pg_stat_activity.wait_event_type='Lock'`을 관측한다. 실제 A 위임 API 검증은 아니다.
- ADMIN/USER/비로그인, CSRF, 없는 ID, 완료 409, 포트 부재 503을 검증했다. IC는 정상 0행과 의도적으로 손상한 테스트 트랜잭션의 네 위반 행을 검사한 뒤 롤백했다. 새 금융 테스트마다 IC-1~4 0행.
- `npm run build`, `npm run lint`, 실행 jar 빌드 통과. 기존 zod 주석 경고만 남는다.
- Chromium 실제 HTTP E2E **1개 통과**: 관리자 로그인, IC 4항목 정상, 재검사 200, 정산 재실행 확인창, A 부재 503, 잔액/정산/원장/job 불변 확인. 응답 가로채기나 브라우저 API 목은 사용하지 않았다.

브라우저 fixture는 전용 PostgreSQL 컨테이너에서 만들었다. 충전 20,000원·후원 5,000원은 실제 API로 처리했고 프로젝트 메타데이터와 PENDING 정산은 SQL로 준비했다. 성공 지급 브라우저 시연·실제 A 위임·전체 demo 로더 및 교차 기능 시연은 **미검증**이다. 테스트 앱과 컨테이너는 검증 후 종료한다.

브라우저 재현: 독립 앱의 `D_E2E_BASE_URL`과 PENDING 정산이 있는 `D_E2E_PROJECT_ID`를 설정하고 frontend에서 `playwright test --config src/features/admin-ops/playwright.config.ts settlement.e2e.ts`를 실행한다. 이 검증은 A 포트가 없는 현재 구성을 대상으로 하며 실제 A 도입 뒤 성공 지급 흐름으로 확장해야 한다. 환불 E2E 실행에는 추가로 `D_E2E_REFUND_ID`가 필요하다.

원문 결과: [d-settlement-verification.txt](evidence/d-settlement-verification.txt).

![정합성 검사 정상](evidence/d-integrity-healthy.png)

![대표 조회 미연동 시 지급 보류](evidence/d-settlement-awaiting-team.png)
