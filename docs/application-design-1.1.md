# 응용프로그램 설계서 1.1 구현 환경 갱신

2026-12-08 확정 구현 기준. 첨부된 `응용설계서_출력.pdf`의 1.1절에서 프레임워크 미정·Spring Boot 제안 문구를 다음으로 갱신한다. 원본의 다른 화면·업무 정의는 유지한다.

| 구분 | 설계 내용 |
|---|---|
| 사용자 환경 | PC 웹 브라우저, 한국어 UI, 원 시안 1440px 데스크톱 기준 |
| 프론트엔드 | React 19.2 · TypeScript 5.9 · Vite 7.2 · Tailwind CSS 4. React Router 7로 역할별 화면을 구성하고 TanStack Query 5로 API 결과·캐시를 관리한다. Node.js 22.12 이상 |
| 애플리케이션 서버 | Java 21 · Spring Boot 3.5.16 · Spring JDBC · Spring Security. 서버 세션·CSRF와 현재 팀 권한을 검사하고 후원·취소·환불·정산을 트랜잭션으로 처리한다. HikariCP 최대 10, lock_timeout 5초 |
| 데이터베이스 | PostgreSQL 16, UTF8, Asia/Seoul 기준 시각. 20개 업무 테이블과 인덱스·뷰·제약·트리거, Flyway 마이그레이션. 금액은 BIGINT 원 단위, 수수료는 NUMERIC |

근거: backend/build.gradle, backend/src/main/resources/application.yml, frontend/package.json과 lockfile, V1/V101/V201/V202. 검증: PostgreSQL 16 통합 테스트·Vitest·Playwright·CI. PDF 갱신본은 1.1절이 있는 페이지를 다시 조판하며 다른 원본 페이지는 그대로 보존한다.
