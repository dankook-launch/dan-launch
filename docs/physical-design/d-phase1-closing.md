# D Phase 1 — 마감 트랜잭션과 환불 연결

작성일: 2026-12-02. 기준 main: `5a9c155` (PR #22 머지).
관련 요구사항: D-01·D-02·D-05(대상 생성), A-08·B-07(즉시 환불 포트).
관련 이슈: #8. 실제 지급과 A/B 업무 통합까지 완료한 기록은 아니다.

## 구현과 데이터 소유권

- `ClosingRepository`: 종료된 ONGOING 프로젝트 최대 50개 조회, 잠금 재확인, PAID 집계, 판정 컬럼 및 D 대상 테이블 기록.
- `ProjectClosingWorker`: 프로젝트 1건의 원자적 처리. 외부 트랜잭션이 필수다.
- `ClosingService`: 트랜잭션 밖에서 후보를 순회하고 프로젝트별 `transactionTemplate` 실행. 실패하면 롤백이 끝난 뒤 `requiresNewTx`로 실패 job을 기록하고 다음 후보 처리.
- `ClosingScheduler`: 공통 `app.scheduler.delay-ms` 주기로 마감 실행. `app.scheduler.enabled=false`일 때 Bean 자체를 생성하지 않는다. 환불·정산 지급 배치는 Phase 2에서 연결한다.
- `RefundServiceImpl`: 공통 RefundService의 유일한 Bean. 지침 D.2에 따라 `TemporaryRefundService` 제거. Wallet/Ledger 포트와 V1·공통 설정은 유지했다.

## 프로젝트 1건 처리 순서

1. DB `clock_timestamp()` 기준 종료 여부와 ONGOING 상태를 `FOR UPDATE`로 재확인한다. 다른 작업이 이미 판정했다면 아무것도 쓰지 않는다.
2. `status='PAID'` 후원만 합산한다. `WalletService` 조회 결과와 다르면 예외로 종료한다. 지갑 잠금·잔액 변경을 D SQL로 구현하지 않는다.
3. 목표액 이상이면 SUCCEEDED, 미달이면 FAILED로 바꾸고 확정 금액·판정 시각을 저장한다.
4. 성공은 PENDING 정산 및 포함 결제 상세를 생성한다. 수수료는 `FLOOR(유효 후원액 × 프로젝트 수수료율)`이다. Java BigDecimal 계산과 V1 CHECK가 같은 규칙을 적용한다. 상세 합계가 확정액과 다른 경우 전체를 롤백한다.
5. 실패는 PAID 후원 결제별 PENDING/FUNDING_FAILED 환불을 등록한다. `UNIQUE(payment_id)`와 ON CONFLICT로 중복을 방지한다. 후원 0건은 FAILED 및 환불 0건이다.
6. CLOSE/DONE job을 같은 트랜잭션에서 기록한다. 실패 시 판정과 대상 생성을 모두 롤백한 뒤 CLOSE/PARTIAL_FAIL job을 별도 트랜잭션에 남긴다. 상세 원인은 서비스 로그로 남긴다(V1 job에는 사유 컬럼 없음).

## 동시성과 원자성

- B의 후원·취소가 프로젝트 FOR SHARE를 유지한다는 공통 계약을 사용한다. 마감 FOR UPDATE는 해당 트랜잭션 커밋을 기다린 뒤 PAID 합계를 읽는다.
- 동시에 마감 2건이 실행돼도 두 번째는 잠금 획득 후 ONGOING 조건을 충족하지 않아 정산·job을 추가하지 않는다.
- 즉시 환불은 MANDATORY로 호출자에 참여한다. 신규 refund 등록 후 C 원장 호출이 실패하면 refund와 호출자의 변경을 함께 롤백한다.
- PostgreSQL UNIQUE 오류는 제약 이름으로 ALREADY_REFUNDED에 매핑한다. 오류로 중단된 트랜잭션에서 SQL을 계속 실행하지 않는다.
- 후보 수 50개와 fixed delay는 원문 그대로다. 많은 후보·잠금 대기가 있는 경우까지 ‘종료 후 1분 이내’를 보장하는 성능 검증은 수행하지 않았다.

## 테스트 범위와 한계

`ClosingIntegrationTest`는 PostgreSQL 16 Testcontainers와 V1 마이그레이션, 실제 Spring 프록시·JDBC·트랜잭션을 사용한다. A/C 공용 Fixtures·IntegrationTestSupport가 아직 없어 D 테스트 내부에 SQL fixture를 한정했다. 공용 지원이 머지되면 이관한다.

검증 시나리오: 180,000원 성공(수수료 10,800원), 정확한 목표 달성·소수점 버림, 취소/환불 후원 제외, 0건 실패, 마감 전 후보 제외, 중복 판정, 동시 마감, FOR SHARE 대기 후 커밋된 후원 집계, 잔액 불일치 실패 기록·다른 후보 계속 처리·재시도, 정산 상세 불일치 전체 롤백, 환불 Bean 단일성·MANDATORY/NEVER, 실제 UNIQUE 오류와 호출자 롤백, 임시 Ledger 예외 시 환불 등록 롤백.

이는 실제 원장 이동 성공, 후원 API의 마감 후 거부, 정산 지급, IC-1~IC-4 전체 서비스 정합성을 검증한 결과가 아니다. fixture의 지갑 잔액은 테스트 준비용 직접 SQL로 생성하므로 IC 통과 증거로 사용할 수 없다. SQL로 재현한 FOR SHARE 경합은 TS-04 전체를 대체하지 않는다.

실행 결과와 후속 작업은 `../development/d-progress.md`를 참조한다.


## 2026-12-04 실제 서비스 연결 검증

최신 main 7998d11의 B/C 코드와 통합한 백엔드 전체 69개 테스트가 통과했다. `FinancialIntegrationTest`는 공용 PostgreSQL 지원을 상속하고 실제 Ledger/Payment/Wallet/Idempotency 및 B 후원·취소/D 환불을 사용한다. 등록비 원납부자 반환·중복, 호출자 후속 실패 시 원장·잔액 복원, 동시 취소 replay·자리 복구, 실제 후원 트랜잭션의 FOR SHARE가 유지되는 동안 D 마감 FOR UPDATE 대기 및 마감 후 새 후원·취소 거부를 검증했다. 각 금융 시나리오 뒤 IC-1~IC-4가 0행이다. 기존 SQL fixture 기반 ClosingIntegrationTest와 구분한다.

임시 Ledger의 UnsupportedOperationException을 기대하던 테스트는 실제 지갑 잔액 부족을 검증하도록 교체했다. A의 회원/팀/프로젝트 fixture는 테스트 SQL이며 A 업무 API·권한/반려 흐름의 완성을 의미하지 않는다.
