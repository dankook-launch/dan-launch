# Phase 0 검증 기록

검증일: 2026-12-02 (Asia/Seoul). 이슈 #1 범위이며 A Phase 1~3의 업무 기능 완료를 뜻하지 않습니다.

- Java 21, Spring Boot 3.5.16, Gradle 8.14.3, PostgreSQL 16(Testcontainers 및 개발 Compose).
- `gradlew build`: PostgreSQL 통합 테스트 5개 통과. 19개 테이블 생성, 관리자 초기화 멱등성, BCrypt, 세션 ID 교체, 실제 CSRF 쿠키/헤더, 접근 제어, JSON 오류, 지갑 트랜잭션 롤백을 확인했습니다.
- V1 SQL을 공통 문서 5장 코드 블록과 문자열 비교해 동일함을 확인했습니다.
- IC-1~IC-4 SQL 결과 각각 0행. 초기 데이터(플랫폼 지갑·관리자 지갑) 기준입니다. 후원·정산 시나리오는 해당 역할 구현 후 검증합니다.
- 프론트 `npm run build`, `npm run lint`, `npm test` 통과. 인증 캐시 구독 유지 및 안전한 로그인 복귀 경로를 검증합니다.
- Playwright Chromium: 회원가입 준비 화면, 비로그인 보호 경로 이동, 잘못된 비밀번호, 관리자 로그인, 원래 경로 복귀, 모든 준비 화면, 로그아웃 후 관리자 가드, jar의 `/signup` 직접 접근, 미구현 API JSON 404 확인. 브라우저 JavaScript 오류 0건.
- `npm audit`: 취약점 0건. 최초 설치에서 발견된 Vitest 관련 취약점은 5.1.2로 교체했습니다.

## 화면

![회원가입 준비 화면](signup.png)
![관리자 로그인](login.png)
![관리자 레이아웃](admin.png)

## 인계 및 병합 조건

회원가입 제출·팀/프로젝트 기능은 후속 A 이슈, 금융 포트 구현은 C/D 이슈입니다. 임시 포트 교체 방법은 루트 README를 확인하세요.
CI 결과와 팀 채팅 공유 확인은 PR에서 별도로 확인한 뒤 squash merge합니다. 이 파일의 로컬 검증 결과가 팀 채팅 공유 증거를 대신하지 않습니다.
