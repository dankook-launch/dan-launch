# C 작업 진행

## Phase 0 — #3

- 공통 6.3의 포트 계약을 유지해 wallet 패키지에 4종 구현 초안을 작성했다.
- 실제 Bean으로 교체하며 C 임시 구현 4개를 제거했다. RefundService는 D 소유다.
- 원장 이동은 MANDATORY 트랜잭션에서 전체 지갑을 ID 오름차순으로 먼저 잠그고 조건부 출금, 입금, 원장 INSERT를 처리한다.
- 결제 대상·금액·원장 원인 조합을 DB 제약과 동일하게 검증한다.
- 요청 키는 첫 INSERT로 선점하고 업무 완료 시 성공 기록, 업무 롤백 후 별도 트랜잭션에서 실패를 기록한다. 기존 성공 기록을 실패로 덮어쓰지 않는다.
- Phase 1 #7에서 실제 PostgreSQL 동시성·정합성 테스트 기반 및 충전 API/화면을 완성한다.

## Phase 1 — #7

- ChargeFacade → ChargeTxService로 트랜잭션과 실패 기록을 분리하고 충전·지갑 API를 연결했다.
- IntegrationTestSupport(PostgreSQL 16 JVM 공유), Concurrency를 제공한다.
- 지갑 충전 화면, 잔액 칩과 공개 useWallet/walletKeys를 연결했다. 결과 불명 재시도는 원래 금액과 키를 보존한다.
- C01·C02·C03·C04·C05·TS02·TS05 통합 테스트를 추가했다. 원장 원시 연산 검증과 상위 업무 워크플로 검증을 구분한다.
- 검증: PostgreSQL 16 전체 백엔드 테스트 48개 성공, 프론트 build/lint 및 단위 테스트 9개 성공. 실제 Chromium에서 로그인·30,000원 충전·동일 키 replay·새로고침 후 잔액 보존을 확인했다.
- 브라우저 스크린샷으로 잔액 카드 대비 문제를 발견해 C 화면 안에서 수정했다. Vitest는 src 단위 테스트, Playwright는 e2e로 분리한다.
