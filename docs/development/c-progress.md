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

## Phase 2 — #11

- 회원 거래 내역과 관리자 수입 API/화면을 연결했다. 원장 누적합을 필터 전에 계산하고 날짜는 서울 기준 `[from 00:00, to+1일 00:00)`으로 해석한다.
- 수입·플랫폼 잔액은 같은 SQL 스냅샷에서 계산해 동시 거래 중 허위 불일치를 방지한다. 기본 READ COMMITTED 규약을 유지한다.
- CI를 독립 backend/frontend 작업으로 나누고 push/PR 검증을 실행한다. Dockerfile, 운영 Compose, build.sh를 제공한다.
- 정산 FEE/PAYOUT, 등록비와 반환을 실제 원장으로 생성해 C07 일치와 IC-1~4를 검증한다. 화면 E2E는 실제 API에 연결한다.
- 통합 선행 이슈: main에는 D의 RefundServiceImpl과 TemporaryRefundService가 함께 있다. C 수입 테스트는 실제 구현 Bean을 명시해 검증하며 D 파일은 수정하지 않는다. B의 취소 경로는 지연 조회 시 중복 Bean 문제가 발생하므로 전체 시연 전에 D의 임시 구현 제거가 필요하다.
- 검증: 전체 백엔드 테스트 52개 성공, IC-1~4 0행, 프론트 build/lint/9개 단위 테스트 성공. Chromium 지갑/거래 내역·수입 필터 E2E 2개 성공 및 스크린샷 검토. 운영 Docker 이미지 빌드 성공. 전체 배포·17단계 시연은 #15에서 다룬다.

## Phase 3 — #15 (부분 완료, 이슈 열림 유지)

- 운영 Compose 단일 서버 기동 리허설을 수행하고 C 화면 E2E를 배포 서버에 실행한다.
- `demo.spec.ts`로 실제 OpenAPI/가입 화면의 선행 계약을 검사한다. 누락을 skip/통과로 처리하지 않는다.
- A 가입·팀·프로젝트·심사 기능, D 마감·정산·리워드·운영 화면·시연 로더가 main에 없어 전체 17단계 자동화를 완료할 수 없다. 상세 단계표는 c-e2e-status.md에 기록했다.
- C 소유권 밖의 기능이나 공통 계약을 임의 구현하지 않는다. 전체 완료를 의미하는 Closes #15는 사용하지 않는다.
