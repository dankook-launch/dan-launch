# 단국 Launch

단국대 학생 개발팀(디지털 제품·공연·출판·기타 행사)의 제작비를 교내에서 모으는 **목표 달성형 펀딩 웹사이트**입니다.
데이터베이스설계 과목 팀 프로젝트 (지도교수: 나연묵 · 작성자: 강동규, 문형주, 박세웅, 정유찬)

- 실제 결제 없음: 가상 잔액 충전(1회 1,000~500,000원) 후 후원
- 종료 시각에 유효 후원액 ≥ 목표면 성공 → 정산(수수료 6%), 미만이면 후원 건별 전액 환불
- 성공 후 리워드 코드 모의 이메일 발송 또는 직접 지급 표시

## 기술 스택

| 계층 | 기술 |
|---|---|
| 프론트엔드 | TypeScript 5 + Vite, React 19, React Router 7, TanStack Query 5, axios, react-hook-form + zod, Tailwind CSS 4 |
| 백엔드 | Java 21, Spring Boot 3.5.x, Gradle(Groovy), Spring JDBC(`NamedParameterJdbcTemplate`, **JPA 사용 금지**), Flyway |
| DB | PostgreSQL 16 |
| 인증 | Spring Security 세션 쿠키 + CSRF 쿠키, BCrypt |
| 테스트 | JUnit 5, MockMvc, Testcontainers(PostgreSQL 16), Playwright(E2E) |
| 배포 | 프론트 빌드를 Spring Boot jar에 포함한 단일 서버 + Docker Compose |

자세한 근거는 [`docs/단국Launch_00_기술스택선정_공통개발표준.md`](docs/단국Launch_00_기술스택선정_공통개발표준.md) 2장을 보세요.

## 실행 방법 (개발)

17단계 실제 연속 시연의 전용 DB·계정·실행 방법은 [시연 실행서](docs/development/demo-runbook.md)를 참고하세요. `demo` 프로필은 기존 데이터가 있는 DB를 초기화하지 않습니다.

필수: **JDK 21**, **Node.js 22.12 이상(22 LTS 권장) + npm**, **Docker Desktop/Linux Docker**.
명령은 저장소 루트에서 시작합니다. Windows에서는 `./gradlew` 대신 `./gradlew.bat`를 사용할 수 있습니다.

```bash
# 1. 개발 DB (PostgreSQL 16)
docker compose up -d

# 2. 백엔드 (http://localhost:8080, API 문서 /swagger-ui.html)
cd backend
./gradlew bootRun

# 3. 프론트엔드 (http://localhost:5173, /api 는 8080으로 프록시)
cd frontend
npm ci
npm run dev
```

백엔드와 프론트는 각각 별도 터미널에서 실행합니다(`frontend`는 `backend`의 하위 폴더가 아닙니다).
브라우저에서 `http://localhost:5173/signup`을 열면 회원가입 준비 화면이 표시됩니다.
`http://localhost:5173/login`에서 개발 관리자 `admin@dankook.ac.kr` / `admin1234!`로 로그인할 수 있습니다.
`ADMIN_EMAIL`, `ADMIN_PASSWORD` 환경변수로 초기 계정을 바꿀 수 있습니다. 이미 존재하는 회원의 비밀번호는 재시작 시 변경하지 않습니다.
이 기본 비밀번호는 로컬 개발 전용이며 외부 공개 시 반드시 변경해야 합니다.

Phase 0에는 관리자 로그인·로그아웃·현재 회원 API만 동작합니다. 회원가입 제출, 팀·프로젝트·후원·금융 기능은 후속 이슈에서 구현하며 화면에는 준비 상태를 표시합니다.
`GET /api/auth/me`가 CSRF 쿠키를 발급하고, 로그인·로그아웃 후 재조회하여 토큰을 갱신합니다.
API는 Vite의 `/api` 프록시를 사용하므로 프론트에 별도 API 주소나 CORS 설정이 필요하지 않습니다.

### 검증

```bash
# frontend 디렉터리
npm ci
npm run lint
npm test
npm run build

# backend 디렉터리 (Docker 엔진 실행 필요)
./gradlew build
```

백엔드 테스트는 Testcontainers로 별도 PostgreSQL 16을 생성합니다. 개발 DB를 초기화하지 않습니다.
Docker를 사용할 수 없으면 통합 테스트는 실패하며 자동으로 건너뛰지 않습니다.
`backend/src/test/resources/integrity.sql`은 공통 문서 10장의 IC-1~IC-4이며 테스트에서 각각 0행을 확인합니다.
테스트 결과: `backend/build/reports/tests/test/index.html`.

프론트 빌드 후 `./gradlew bootJar`를 실행하면 `frontend/dist`가 jar에 포함됩니다.
`java -jar backend/build/libs/dan-launch-0.0.1-SNAPSHOT.jar`로 실행하면 `http://localhost:8080`에서 SPA·API를 함께 제공합니다.
Docker 배포용 `Dockerfile`과 `docker-compose.prod.yml`은 C의 후속 작업입니다.

### Phase 0 공통 골격 인계

- `backend/.../common/port`의 시그니처와 `V1__baseline.sql`은 공통 문서를 따릅니다. V1은 문서 SQL과 동일하며 변경하지 않습니다.
- `common/port/temp/TemporaryWalletService`는 가입/관리자 초기화에 필요한 지갑 생성·조회만 제공합니다. C의 실제 구현 PR에서 삭제합니다.
- `TemporaryPaymentService`, `TemporaryLedgerService`, `TemporaryIdempotencyService`, `TemporaryRefundService`는 미구현 호출 시 예외를 던집니다. C/D의 해당 구현 PR에서 삭제해 빈 충돌을 방지합니다.
- `TeamAuthorization`은 계약만 제공하며 구현과 회원가입 API는 A Phase 1에서 연결합니다.
- 모든 feature는 `routes.tsx`, `api.ts`, `index.ts`를 갖습니다. `benefit`은 프로젝트 편집 탭용이므로 독립 라우트 없이 빈 배열을 제공합니다.
- 헤더의 `WalletBalanceChip`은 잔액을 표시하지 않는 준비 상태입니다. C가 실제 잔액 API와 연결합니다.
- `.github/workflows/ci.yml`은 Phase 0 PR 검증을 위한 최소 CI입니다. 이후 CI·배포·E2E 확장은 C가 맡습니다.

## 역할 분담 (수직 분할: 각자 DB·API·화면까지)

| 역할 | 담당 | GitHub | 소유 테이블 | 기능 ID | 문서 |
|---|---|---|---|---|---|
| **A** 회원·개발팀·프로젝트 + 저장소·프론트 골격 | 박세웅 | @sewoong02 | member, team, team_member, project, review, notice | A-01~A-13 | [A 문서](docs/단국Launch_풀스택개발문서_A_회원-개발팀-프로젝트.md) |
| **B** 혜택 그룹·후원 | 강동규 | @donggyu-kang | benefit, pledge, pledge_benefit | B-01~B-09 | [B 문서](docs/단국Launch_풀스택개발문서_B_혜택그룹-후원.md) |
| **C** 지갑·결제·원장 + CI·배포·E2E | 문형주 | @moon4528 | wallet, payment, transfer, request_key | C-01~C-07 | [C 문서](docs/단국Launch_풀스택개발문서_C_지갑-결제-원장.md) |
| **D** 마감·환불·정산·리워드 | 정유찬 | @uchanni | job, refund, settlement, settlement_item, delivery, email_log | D-01~D-10 | [D 문서](docs/단국Launch_풀스택개발문서_D_마감-환불-정산-리워드.md) |

개발할 때는 **자기 역할 문서 하나만** 보면 됩니다(Part 1 공통 기준이 각 문서에 포함).

## 협업 규칙

### 브랜치·커밋·PR
- 작업은 브랜치에서 하고 PR로 `main`에 합친다. 리뷰 승인은 필수가 아니며 **본인이 직접 squash merge** 해도 된다.
- 브랜치명: `feat/{역할}-{기능ID}-설명` (예: `feat/B-03-pledge`)
- 커밋: `[B-03] 후원 API·확인 화면`
- CODEOWNERS로 담당자가 리뷰어로 자동 지정된다. `common/`, `shared/`, `app/` 변경 PR은 머지 전에 팀 채팅방에 한 번 공유한다.
- CI(백엔드 테스트 + 프론트 `npm run build` + `npm run lint`)가 통과한 뒤 머지한다.

### 소유권
- 자기 소유 테이블만 INSERT/UPDATE/DELETE. 남의 테이블 변경은 그 주인의 포트 인터페이스(`common/port`) 호출. 읽기 전용 SELECT 조인은 자유.
- 프론트는 자기 `features/*` 폴더만 수정. 다른 feature는 그 feature의 `index.ts`에서 export 된 것만 import.
- 기술 스택, DDL, API 규약, 포트 인터페이스, 잠금 순서, 라우트, 파일 위치는 임의로 바꾸지 않는다. 바꿔야 하면 이슈에 "팀 합의 필요"를 남긴다.

### 마이그레이션 번호대
| 파일 | 담당 |
|---|---|
| `V1__baseline.sql` | 공통 — **아무도 수정하지 않음** |
| `V101__a_*` ~ | A |
| `V201__b_*` ~ | B |
| `V301__c_*` ~ | C |
| `V401__d_*` ~ | D |

머지된 마이그레이션은 고치지 않고 새 파일을 추가합니다.

### 최우선 작업 (늦으면 나머지가 막힘)
1. **A** Phase 0 모노레포 골격
2. **C** 포트 4종 + 테스트 기반 (4일차까지)
3. **D** `RefundService` (5일차까지)

## 완료 정의
백엔드 기능 + API 테스트 + 담당 TS 테스트 통과 + 정합성 SQL 0행 + 프론트 화면이 실제 API와 연결되어 공통 문서 13장 시연 시나리오의 자기 단계가 브라우저에서 동작 + 물리적 설계서 담당 섹션 원고.

## C 배포·브라우저 검증

운영 Compose 환경변수·실행·중지 절차는 [배포 안내](docs/development/c-deployment.md)를 참고하세요. 실제 C 화면 E2E와 전체 17단계 시연의 선행 상태는 [E2E 진행 현황](docs/development/c-e2e-status.md)에 구분해 기록합니다.
