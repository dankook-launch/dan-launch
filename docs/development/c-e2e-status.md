# C Phase 3 — 전체 시연 상태

기준: 2026-12-08, #15 / PR #29. PR #51이 병합된 main 2ffd4c3을 실제 merge commit으로 통합했다. 서비스 기반 demo와 실제 단일 서버의 **1~17단계 연속 시연 1건(242.3초), 실패·스킵 0**을 확인했다. `demo-full.spec.ts`가 전체 실행이며 `demo.spec.ts`는 선행 계약 진단이다.

## 최신 확인 결과

최종 통합 브랜치에서 실제 단일 서버의 선행 계약 진단·후원/취소/경쟁·수입·지갑 브라우저 **4건 통과(23.3초)**. `backend`, `frontend/src`, lockfile, 전체 시연 테스트/설정은 main 2ffd4c3과 동일함을 diff로 확인했다.

PR #51의 backend 173건, frontend 9건/build/lint, CI 4건 통과와 팀 공유를 확인했다. [시연 실행서](demo-runbook.md), [17단계별 실행 근거](../physical-design/evidence/demo-verification.json)를 참조한다. 실제 환불 실패 1건 → 관리자 재실행 → 60,000원 회복 → 중복 409 및 IC-1~4 0행까지 연속 검증했다. demo 로더·15단계·전체 연결은 모두 완료됐으며, PR #29 자체의 최종 CI·공유 확인·병합만 별도 진행한다.

전체 실행: 새 전용 DB를 demo 프로필로 시작하고 `E2E_BASE_URL=http://localhost:8080 npx playwright test --config playwright.demo.config.ts`. 실제 배포 Compose 검증과 선행 진단/개별 후원 테스트는 아래 기존 근거를 유지한다.

## PR #51 이전의 단계별 검증 기록

| 단계 | 구현 및 검증 근거 | 남은 범위 |
|---|---|---|
| 1·3 | auth-team.spec.ts 실제 가입·팀·위임·탈퇴 | 시연 표의 대표 되돌리기까지 한 연속 흐름으로 연결 |
| 2 | wallet.spec.ts 충전 30,000원·동일 키 replay | 신규 시연 계정 흐름과 연결 |
| 4~7 | project-review.spec.ts 실제 작성·혜택·등록비·보완·재심사·승인·자동 시작 | 같은 프로젝트의 이후 단계와 연결 |
| 8~10 | pledge-integration.spec.ts 실제 A 등록/심사 프로젝트 탐색·25,000원 후원·취소·두 브라우저 마지막 자리 경쟁 통과 | 단일 시연과 연결 |
| 11~14 | project-lifecycle.spec.ts 실제 대표 변경·180,000원 마감·169,200원 지급·출시·Q3 재시도·재발송·CSV·B 코드 표시 통과 | 단일 시연과 연결 |
| 15 | 실제 D 환불/재실행 서비스 및 PostgreSQL 테스트 존재 | demo 전용 장애 주입·데이터 로더 및 관리자 실패 재실행 브라우저 시나리오 미완료 |
| 16 | revenue.spec.ts 수입, lifecycle/pledge-integration의 IC-1~4 0행 | 전체 시연 최종 화면 연결 |
| 17 | lifecycle의 일반 팀원 심사 요청 403 및 DRAFT/등록비/심사 이력 불변 | 시연 순서의 마지막 단계로 연결 |

이번 추가 실행: 선행 계약 진단 + 후원/취소/경쟁 2개 통과(17.3초). 경쟁은 실제 POST를 두 브라우저가 제출할 때까지 barrier로 모은 뒤 서버로 보낸다. 응답·잔액을 위조하지 않는다. 결과는 201/409 하나씩, 패자는 BENEFIT_CHANGED와 차감 0원, 승자는 25,000원 차감이다. 데이터 준비도 A/B/C 실제 API를 사용하며 직접 DB INSERT/상태 변경이 없다.

Q3는 PR #49로 main에 병합되었다. 아래 2026-12-04의 A/D 부재·Q3 미구현 표시는 역사 기록이며 현재 차단 사유가 아니다. #15/PR #29는 demo 로더·15단계·연속 17단계가 남아 OPEN/draft를 유지한다.

개발 Vite에서 진단할 때 `E2E_BASE_URL=http://127.0.0.1:5175`, `E2E_API_BASE_URL=http://localhost:8080`을 지정한다. `/v3/api-docs`는 Vite의 `/api` 프록시 밖이므로 별도 API 주소가 필요하다. 단일 서버 배포는 두 값을 같은 주소로 설정한다. 실행: `npx playwright test demo.spec.ts pledge-integration.spec.ts`.

## 실행

```sh
# C 화면과 배포 검증 (실제 서버 필요)
cd frontend
E2E_BASE_URL=http://localhost:8080 E2E_ADMIN_PASSWORD='<관리자 암호>' npx playwright test wallet.spec.ts revenue.spec.ts
# 전체 시연 선행 계약 진단 — 누락 시 실패하며 skip으로 숨기지 않음
E2E_BASE_URL=http://localhost:8080 npx playwright test demo.spec.ts
```

PowerShell은 `$env:E2E_BASE_URL='http://localhost:8080'`처럼 환경변수를 설정한다. 관리자 계정도 `E2E_ADMIN_EMAIL`로 지정할 수 있다. 테스트는 충전을 실제로 수행하므로 검증 전용 DB에서 실행한다. 단위 테스트는 `npm test`, 브라우저 테스트는 `npx playwright test`로 분리한다.

## 2026-12-04 당시 13장 단계별 상태 (과거 기록)

| 단계 | 확인 범위 | 현재 상태와 선행 담당 |
|---|---|---|
| 1 | 가입 → 로그인 → 잔액 칩 | 기존 관리자 로그인·잔액 칩 검증. 신규 가입 화면 비활성, signup API 없음(A #5) |
| 2 | 30,000원 충전·동일 요청 replay | wallet.spec.ts 실제 API 검증 성공 |
| 3 | 팀 생성·팀원 추가·대표 위임 | 팀 기능 미구현(A #5) |
| 4 | 프로젝트 작성·혜택 편집 | 프로젝트 작성 기능 필요(A #9); B 혜택 기능은 존재 |
| 5 | 심사 요청·등록비 | A #9 심사 요청 필요. C 원장 단위 연계는 통합 테스트 검증 |
| 6 | 보완·재요청·승인 | A #9 필요 |
| 7 | 자동 모집 시작 | A #9 필요. 구현 후 expect.poll 최대 3분 적용 |
| 8 | 탐색·후원 | B 기능 존재. D 시연 계정·프로젝트 데이터 필요(#16) |
| 9 | 후원 취소·환불 | D 실제/임시 RefundService 중복 Bean 제거 필요(#8) |
| 10 | 마지막 자리 경쟁 | B 통합 테스트 존재. 브라우저 2개 컨텍스트와 D 시연 데이터 필요 |
| 11 | 자동 마감·정산 | D #8·#12 필요. C FEE/PAYOUT 원장·수입은 PostgreSQL 테스트 검증 |
| 12 | 출시 등록 | A #9 및 D 정산 화면 필요 |
| 13 | 리워드 배정·실패 재발송·CSV | D #16 필요 |
| 14 | 후원자 리워드 확인 | D 리워드 배정 및 B 내 후원 연계 필요 |
| 15 | 미달 마감·환불 실패 재실행 | D #12·#16 필요. 구현 후 expect.poll 최대 3분 적용 |
| 16 | 플랫폼 수입·정합성 | C 수입 E2E 성공. D 정합성 화면 필요(#16); SQL IC-1~4는 C 테스트에서 0행 확인 |
| 17 | 권한 없는 심사 API 요청 거부 | A 심사 요청 API 필요(#9) |

## 당시 처리 방침 (현재 결과는 위 최신 확인 우선)

`demo.spec.ts`는 실제 서버의 OpenAPI와 가입 화면을 검사하는 선행 게이트다. 17단계 자동화가 완성되었다는 뜻이 아니다. A/D의 API·화면·testid 및 demo 데이터가 들어온 뒤 순서대로 동작을 추가하고, 마지막 자리 경쟁은 독립 세션 두 개로 실행한다. 마감 대기는 임의 고정 sleep 대신 expect.poll로 상태를 확인한다.

배포 리허설과 C 검증 결과는 별도로 기록한다. #15는 전체 17단계가 실제로 통과할 때까지 닫지 않는다. 선행 작업을 C의 가짜 운영 API나 임의 DB 변경으로 대체하지 않는다.
