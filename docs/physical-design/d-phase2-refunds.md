# D Phase 2 — 환불 배치와 관리자 운영

작성일: 2026-12-04. 기반 main 7998d11 + D Phase 1 bd5d41a. 요구사항 D-03/D-04 및 운영 조회. Phase 2 전체 완료 기록은 아니다.

## 트랜잭션 경계

1. 스케줄러가 마감 판정 후 `runPending()`을 실행한다. FAILED 프로젝트의 FUNDING_FAILED/PENDING 환불만 자동 후보이며 프로젝트 최대 50개를 순회한다.
2. 프로젝트별 REFUND/RUNNING job을 별도 트랜잭션에 만들고, 대상 환불마다 업무 TransactionTemplate을 연다. 조정자는 NEVER, worker는 MANDATORY다.
3. pledge → refund 순으로 잠근 뒤 상태를 재확인한다. DONE은 재지급 없이 완료로 집계한다. 자동 처리 중 FAILED로 바뀐 대상은 지급하지 않고 해당 job 실패 건수에 포함한다. 관리자 재실행만 FAILED 처리가 가능하다.
4. 환불 사유·프로젝트 실패 상태·원결제/후원 회원 및 금액 일치를 확인한다. C LedgerService가 지갑 잠금과 금전 이동·원장 기록을 담당하며 D는 지갑을 직접 갱신하지 않는다.
5. 잔액/원장, refund DONE·attempt_count 증가·오류 제거·완료 시각, pledge REFUNDED를 같은 트랜잭션에 확정한다.
6. 예외가 반환되어 업무 롤백이 끝난 다음 REQUIRES_NEW로 FAILED·시도 횟수·오류(최대 500자)를 저장한다. WHERE status<>'DONE'으로 늦은 실패가 다른 실행의 완료를 덮어쓰지 못하게 한다.
7. 전체 대상 완료 후 job의 completed/failed와 DONE/PARTIAL_FAIL·종료 시각을 기록한다. 중복 실행의 이미 DONE 대상은 성공 건수에 포함될 수 있으나 transfer는 추가하지 않는다. 단건 관리자 재실행이 잠금 뒤 DONE을 확인하면 409로 응답한다.

실패 기록 자체의 DB 오류는 로그에 남기고 나머지 환불을 계속 처리한다. 이 경우 해당 환불의 실패 메타데이터는 남지 않을 수 있으므로 로그와 RUNNING/실패 job 감시가 필요하다. 프로세스 중단 후 RUNNING job 정리 자동화는 이번 범위가 아니다.

## API·화면

- GET `/api/admin/operations`: 판정 프로젝트와 목표·확정액, PENDING/DONE/FAILED 환불 수, 정산 상태. page>=0, size 1~100, 판정 시각·ID 역순.
- GET `/api/admin/operations/projects/{id}`: 환불·정산·포함 결제·정산 원장·job. 없는 프로젝트 404.
- POST `/api/admin/refunds/{id}/retry`: 대기/실패 목표 미달 환불 1건. 완료/다른 사유 409, 없는 ID 404.
- POST `/api/admin/operations/projects/{id}/refunds/retry`: 대기·실패 전체 재실행, 완료 대상 제외. 응답 `{completed,failed}`.
- 공통 ADMIN 보안과 CSRF를 사용한다. URL 필터에서 비회원 401·일반 회원 403을 검증했다.
- 운영 목록·상세, 환불 확인 대화상자·알림, 완료 항목 비활성화, 작업 이력, 정산 읽기 탭을 제공한다. 현재 사용자도 환불 수령인이 될 수 있으므로 성공 후 walletKeys.all도 무효화한다.
- 정산 지급/재실행과 `/admin/integrity`는 후속 구현이며 동작하는 것처럼 표시하지 않는다.

## 검증

- 전체 백엔드 77개 통과, 실패·스킵 0. 새 배치/운영 통합 테스트 8개는 실제 PostgreSQL 16·B/C/D 서비스 사용.
- TS-08: 3건 중 1건 실패 → 성공 2/실패 1, 해당 후원·잔액 유지, 자동 실행은 FAILED 제외, 관리자 재실행 후 3건 완료. 등록비는 반환하지 않는다.
- TS-09: 같은 환불 동시 처리 2건 → transfer 1건, 잔액 1회 증가. 뒤늦은 실패 기록으로 DONE이 변경되지 않는다.
- 테스트 전용 DB 트리거로 원장 INSERT 뒤 refund DONE UPDATE를 실패시켜 원장·잔액·후원 전체 롤백, 별도 실패 기록, 이후 재실행 성공을 확인했다. 트리거는 테스트 finally에서 제거하며 운영 마이그레이션에는 없다.
- 관리자 권한·CSRF·완료 재실행 409·잘못된 페이지·없는 ID, 프로젝트 범위를 벗어나지 않는 정산 상세, 마감 후 환불 스케줄러 순서 검증.
- 각 금융 시나리오 후 IC-1~IC-4 0행. 프론트 build/lint, bootJar 통과.

## 브라우저 재현 범위

`frontend/src/features/admin-ops/operations.e2e.ts`와 역할 내부 `playwright.config.ts`를 사용한다. 공용 설정은 수정하지 않는다.

독립 테스트 PostgreSQL과 빌드 앱을 사용하고 스케줄러는 끈다. 테스트 계정으로 실제 충전 API와 B 후원 API를 호출해 5,000원 후원 2건을 만든다. A API와 demo 로더가 없어 팀·프로젝트·혜택 및 FAILED 판정/환불 대기 상태만 SQL fixture로 준비한다. 환불 1건 FAILED(attempt=1), 1건 PENDING(attempt=0)이 초기 조건이다. 지갑/원장을 직접 조작하지 않는다. 테스트는 이 데이터를 소비하므로 재실행 시 새 프로젝트를 준비한다.

```sh
cd frontend
D_E2E_BASE_URL=http://127.0.0.1:임시포트 \
D_E2E_PROJECT_ID=테스트프로젝트ID D_E2E_REFUND_ID=실패환불ID \
./node_modules/.bin/playwright test --config src/features/admin-ops/playwright.config.ts
```

테스트 로그인 계정은 E2E_ADMIN_EMAIL/E2E_ADMIN_PASSWORD로 지정할 수 있다. 대상 계정이 두 후원의 원납부자여야 잔액 검증이 성립한다. 테스트 전용 DB에서만 실행한다. 이는 A 업무 흐름 및 서비스 기반 demo 로더의 완료를 의미하지 않는다.

검증 캡처: evidence/d-phase2-operations-list.png, evidence/d-phase2-refunds-done.png, evidence/d-phase2-refund-jobs.png.

최종 Chromium E2E 1개 통과: 운영 목록 → 실패 환불 개별 재실행 → 나머지 대기 건 전체 재실행 → 10,000원 잔액 증가 및 상단 잔액 표시 갱신 → 새로고침 후 완료 유지 → 완료 환불 API 409. 동일 임시 DB의 IC-1~IC-4도 모두 0행. 캡처 3개를 열어 목록/환불/작업 이력을 검토했다. 초기 실행에서 테스트가 처리 중 버튼 비활성화를 완료로 오인해 응답 전에 잔액을 조회한 문제를 고쳤고, 화면 검토에서 발견한 지갑 캐시 미갱신도 수정했다. 최종 검증은 수정본으로 실행했다.
