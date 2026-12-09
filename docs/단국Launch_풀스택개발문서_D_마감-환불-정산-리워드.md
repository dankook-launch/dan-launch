# 단국 Launch 풀스택 개발 문서 — 역할 D: 마감·환불·정산·리워드 지급

> **사용법**: 이 파일 하나에 기술 스택·공통 규약(Part 1)과 역할 D의 DB·백엔드 API·프론트 화면 상세(Part 2)가 모두 들어 있다. AI 코딩 도구(Claude Code, Cursor, ChatGPT 등)에 그대로 붙여 넣거나, 저장소 루트에 `PROMPT_D.md`로 두고 "PROMPT_D.md 대로 Phase 순서대로 진행해"라고 지시한다. 네 명이 각자 이 문서대로 끝까지 개발해 합치면 하나의 완성된 웹사이트가 되도록 짜여 있다.

## 0. AI에게 주는 지시

너는 '단국 Launch' 팀 프로젝트에서 **역할 D(마감·환불·정산·리워드 지급)** 를 맡은 팀원의 AI 페어 프로그래머다. 팀은 4명(A·B·C·D)이 같은 모노레포에서 **각자 자기 기능의 DB·백엔드 API·프론트 화면을 끝까지** 만든다. 다음을 지켜라.

1. Part 1의 기술 스택, DDL, API 규약, 프론트 구조, 포트 인터페이스, 잠금 순서, 라우트, 파일 위치를 그대로 따른다. 바꿔야 할 이유가 생기면 코드를 바꾸지 말고 "팀 합의 필요" 메모를 남기고 나에게 알린다.
2. 내 소유 테이블(job, refund, settlement, settlement_item, delivery, email_log)만 쓴다. WalletService·LedgerService(C), TeamAuthorization(A)을 호출한다. 예외로 마감 판정은 project 판정 컬럼, 환불 완료는 pledge.status를 갱신한다(Part 1 3.1). 백엔드는 내 패키지, 프론트는 내 `features/*` 폴더만 만들고 고친다. 다른 feature의 코드는 그 feature가 export한 것만 import한다(Part 1 9.6).
3. **RefundService 구현은 A(심사 반려)와 B(후원 취소)가 기다리는 선행 작업이다. C의 포트가 머지되면 곧바로 D.2를 만들어 5일차까지 머지한다. 배치는 "건별 트랜잭션 + 실패는 별도 트랜잭션으로 기록 + 재실행해도 중복 없음"이 핵심이다.**
4. 기능 하나는 **① SQL·서비스 → ② API(컨트롤러 + MockMvc 테스트) → ③ 프론트 api.ts 타입·훅 → ④ 화면 → ⑤ 브라우저에서 실제 API로 확인** 순서로 끝낸다. API 요청·응답 형식은 Part 2 명세와 글자 단위로 같아야 한다(다른 팀원 화면이 그 형식을 쓴다).
5. 화면은 Part 1 9장의 공용 컴포넌트·레이아웃·라벨을 쓰고, 로딩·빈 상태·오류·권한별 버튼 노출을 빠뜨리지 않는다. Part 2에 적힌 `data-testid`를 붙인다.
6. 기능을 끝낼 때마다 `./gradlew test`, `npm run build`, `npm run lint`로 확인하고, Part 2 마지막의 물리적 설계서 원고를 `docs/physical-design/`에 함께 쓴다.
7. 모호한 부분은 요구사항 명세서의 BR·기능 ID와 응용프로그램 설계서의 화면 설명 기준으로 판단하고, 판단 내용을 PR 설명에 적는다.

---

# Part 1. 공통 기준 (A·B·C·D 네 명의 문서에 똑같이 들어 있는 부분)

> 이 Part는 네 명이 따로 개발한 코드를 합쳤을 때 **하나의 완성된 웹사이트**가 되도록 하는 계약서다. 기술 스택, DB 스키마(DDL), API 규약, 프론트엔드 구조, 포트 인터페이스, 잠금 순서, 라우트, 파일 위치는 **임의로 바꾸지 않는다.** 바꿔야 하면 작업을 멈추고 "팀 합의 필요" 메모를 남긴다.

## 1. 프로젝트 요약

**단국 Launch**는 단국대 학생 개발팀(디지털 제품·공연·출판·기타 행사)의 제작비를 교내에서 모으는 **목표 달성형 펀딩 웹사이트**다. 데이터베이스설계 과목 팀 프로젝트이며, 기존 산출물은 요구사항 명세서(BR-01~BR-20, 기능 A-01~D-10, TS-01~TS-12), 개념 설계서, 스키마 설계서 v2.0(19개 릴레이션, SIR-01~SIR-12), 응용프로그램 설계서(UI-01~UI-11)다. 지금 단계는 **물리적 설계서 작성 + 프론트엔드·백엔드 구현 → 완성된 웹사이트 시연**이다.

| 항목 | 규칙 |
|---|---|
| 결제 | 실제 결제 없음. 가상 잔액 충전(1회 1,000~500,000원) 후 사용. 충전 취소·출금 없음 |
| 후원 | 1,000원 이상 자유 금액. 후원 즉시 회원 지갑 → 프로젝트 보관 지갑으로 이동 |
| 혜택 | 혜택 그룹(최소 금액, 선착순 정원 또는 무제한). 누적형(CUMULATIVE)=자격 그룹 전부, 택1형(SINGLE)=자격 그룹 중 최소 금액이 가장 높은 1개 |
| 플랫폼 수익 | 첫 심사 요청 시 등록비 10,000원(반려 시에만 원납부자에게 반환), 성공 수수료 6% = FLOOR(유효 후원액 × 0.06) |
| 판정 | 종료 시각에 유효 후원액(PAID 후원 합계) ≥ 목표면 성공 → 정산(FEE·PAYOUT), 미만이면 실패 → 후원 건별 전액 환불 |
| 리워드 | 성공 후 개발팀이 코드·링크를 입력해 모의 이메일 발송(email_log 기록) 또는 외부(직접) 지급 완료 표시 |

### 1.1 프로젝트 상태 전이

```
DRAFT ──(대표 심사 요청, 첫 요청이면 등록비)──▶ IN_REVIEW
IN_REVIEW ──(관리자 승인)──▶ APPROVED ──(시스템: start_at 도래, 보관 지갑 생성)──▶ ONGOING
IN_REVIEW ──(관리자 보완 요청)──▶ DRAFT        (재요청 시 등록비 없음)
IN_REVIEW ──(관리자 반려, 등록비 반환)──▶ REJECTED (종료)
ONGOING ──(시스템: end_at 도래, 유효 후원액 ≥ 목표)──▶ SUCCEEDED ──(대표 출시·공개 등록)──▶ RELEASED
ONGOING ──(시스템: end_at 도래, 유효 후원액 < 목표)──▶ FAILED
```
후원·취소는 ONGOING이면서 현재 시각 < end_at일 때만 가능하다.

### 1.2 역할 분담 — 각자 **자기 기능의 DB·백엔드 API·프론트 화면까지 끝까지(수직 분할)** 만든다

| 역할 | 소유 테이블 | 기능 ID | 백엔드 API 접두어 | 프론트 화면 | 공통 제공물 |
|---|---|---|---|---|---|
| **A** 회원·개발팀·프로젝트 | member, team, team_member, project, review, notice | A-01~A-13 | `/api/auth`, `/api/teams`, `/api/manage/projects/{id}`(기본정보·심사·소식·출시), `/api/admin/reviews` | 회원가입·로그인, 내 팀·팀원 관리, 프로젝트 작성·편집, 관리자 심사 | 모노레포 골격, 백엔드 `common`, 보안(세션·CSRF), **프론트 앱 골격·라우터·레이아웃·공용 UI 컴포넌트·API 클라이언트**, `TeamAuthorization`, 테스트 픽스처, 물리적 설계서 편집 |
| **B** 혜택 그룹·후원 | benefit, pledge, pledge_benefit | B-01~B-09 | `/api/projects`(공개), `/api/me/pledges`, `/api/manage/projects/{id}/benefits` | 메인·프로젝트 탐색, 프로젝트 상세, 후원 확인·결과, 내 후원, 혜택 그룹 편집기 | `BenefitCalculator` |
| **C** 지갑·결제·원장 | wallet, payment, transfer, request_key | C-01~C-07 | `/api/me/wallet`, `/api/admin/revenue` | 지갑 충전·거래 내역, 관리자 플랫폼 수입, 헤더 잔액 칩 | 지갑·결제·원장·요청 키 서비스, 통합 테스트 기반, **Docker 배포·E2E 테스트** |
| **D** 마감·환불·정산·리워드 | job, refund, settlement, settlement_item, delivery, email_log, reward_batch | D-01~D-10 | `/api/manage/projects/{id}/settlement`, `/api/manage/projects/{id}/rewards`, `/api/admin/operations`, `/api/admin/refunds`, `/api/admin/settlements`, `/api/admin/integrity` | 리워드 지급, 펀딩 결과·정산·출시, 관리자 운영·정합성 | `RefundService`, 스케줄러, 시연 데이터 로더, 백업 |

## 2. 기술 스택 선정 (확정)

응용프로그램 설계서에서 "프레임워크는 팀 확정 후 기재"로 남겨 둔 부분을 아래로 확정한다. 응용프로그램 설계서 1.1절에 이 표를 반영한다.

### 2.1 선정 결과

| 계층 | 선정 기술 (버전) | 선정 이유 | 검토 후 제외한 대안 |
|---|---|---|---|
| 프론트엔드 언어·빌드 | **TypeScript 5 + Vite** (`npm create vite@latest frontend -- --template react-ts`) | 빠른 개발 서버, 타입으로 API 응답 형식을 강제해 4명 코드의 연결 오류를 줄임 | CRA(지원 종료), Next.js(SSR 불필요·학습 부담) |
| UI 라이브러리 | **React 19** | 팀원 접근성 최상, 컴포넌트 단위로 화면을 나눠 맡기 쉬움 | Vue, Thymeleaf(서버 렌더링: 화면·서버가 한 파일에 섞여 병렬 개발 충돌) |
| 라우팅 | **React Router 7** (라이브러리 모드, `react-router` 패키지, `createBrowserRouter`) | 역할별 라우트 파일을 따로 두고 합치기 쉬움 | |
| 서버 상태 | **TanStack Query 5** (`@tanstack/react-query`) | 조회 캐시·재조회·로딩/오류 상태를 일관되게 처리, 후원 후 목록 자동 갱신(invalidate) | Redux(보일러플레이트 과다) |
| HTTP | **axios** (쿠키 세션 + CSRF 헤더 자동 첨부) | `XSRF-TOKEN` 쿠키 → `X-XSRF-TOKEN` 헤더 자동 처리 | fetch 직접 사용 |
| 폼·검증 | **react-hook-form + zod** (`@hookform/resolvers`) | 서버와 같은 검증 규칙을 스키마로 선언 | |
| 스타일 | **Tailwind CSS 4** (`@tailwindcss/vite`) + `clsx` + 아이콘 `lucide-react` | 별도 디자인 없이도 일관된 화면, 응용프로그램 설계서의 흰색·초록 톤을 테마 토큰으로 고정 | MUI·AntD(테마 커스터마이즈 부담) |
| 날짜·식별자 | `dayjs`(+ utc, timezone 플러그인, Asia/Seoul), `uuid`(요청 키) | | |
| 백엔드 | **Java 21, Spring Boot 3.5.x**, Gradle(Groovy) | 응용프로그램 설계서의 제안안, 팀 주력 스택 | |
| API 방식 | **REST + JSON** (`@RestController`, `/api/**`) | 프론트·백엔드 분리, 화면과 무관하게 API 테스트 가능 | GraphQL(과함) |
| DB 접근 | **Spring JDBC (`NamedParameterJdbcTemplate`) + SQL 직접 작성**. JPA 사용 금지 | 복합키(약한 엔터티), 부분 UNIQUE, `FOR UPDATE/FOR SHARE`, 조건부 UPDATE를 SQL 그대로 통제해야 하고 DB 과목 산출물로 SQL이 보여야 함 | JPA/Hibernate(잠금·복합키 제어 불투명), MyBatis(추가 설정 대비 이득 적음) |
| 마이그레이션 | **Flyway** (`flyway-core`, `flyway-database-postgresql`) | DDL 버전 관리 | |
| DBMS | **PostgreSQL 16** | 요구사항 5.1 (부분 UNIQUE 인덱스, 행 잠금) | |
| 인증 | **Spring Security — 세션 쿠키(JSESSIONID) + CSRF 쿠키**, BCrypt | SPA와 같은 출처(프록시·단일 배포)에서 가장 단순하고 안전. 토큰 저장소 문제 없음 | JWT(로그아웃·탈취 대응 부담, 이 규모에 불필요) |
| API 문서 | **springdoc-openapi** (`/swagger-ui.html`) | 프론트 개발자가 백엔드 API를 바로 확인·호출 | |
| 백엔드 테스트 | JUnit 5, Spring Boot Test, MockMvc, Testcontainers(PostgreSQL 16) | 동시성 시나리오는 실제 PostgreSQL에서 검증 | H2(부분 인덱스·잠금 동작이 다름) |
| E2E 테스트 | **Playwright** (`@playwright/test`) | 완성 시연 시나리오(13장)를 자동 재현 | |
| 실행·배포 | 개발: docker-compose(DB) + `bootRun`(8080) + `vite`(5173, `/api` 프록시) / 배포: **프론트 빌드 결과를 Spring Boot jar에 포함한 단일 서버 + Docker Compose(app + db)**, 선택: AWS EC2 | 출처가 하나라 CORS·쿠키 문제 없음, 서버 1대로 시연 | 프론트·백엔드 분리 배포(CORS·도메인 설정 부담) |
| 협업 | GitHub(main 보호, PR 리뷰), GitHub Actions(백엔드 테스트 + 프론트 빌드) | | |

### 2.2 시스템 구성

```
[브라우저: React SPA]
   │  HTTPS(배포) / http://localhost:5173 (개발, Vite가 /api 를 8080으로 프록시)
   │  쿠키: JSESSIONID(세션), XSRF-TOKEN(CSRF)
   ▼
[Spring Boot 3.5 (8080)]
   ├─ /api/**           @RestController (역할별 패키지)  → Service(@Transactional) → JDBC Repository(SQL)
   ├─ /swagger-ui.html  API 문서 (개발)
   ├─ 스케줄러(1분)       모집 시작(A) · 마감/환불/정산(D)
   └─ /**               SPA 정적 파일 (배포 시 frontend/dist 포함, 없는 경로는 index.html)
   ▼
[PostgreSQL 16]  19개 테이블, 부분 UNIQUE·CHECK·트리거
```

## 3. 저장소 구조와 파일 소유권 (모노레포)

```
dan-launch/
├─ docker-compose.yml           (개발용 DB)          ← A
├─ docker-compose.prod.yml, Dockerfile, scripts/build.sh   ← C
├─ .github/workflows/ci.yml                         ← C
├─ README.md                                        ← A
├─ backend/
│  ├─ build.gradle, settings.gradle
│  └─ src/main/java/kr/ac/dankook/launch/
│     ├─ LaunchApplication.java
│     ├─ common/                 ← A가 Phase 0에 생성. 이후 변경은 PR + 전원 리뷰
│     │  ├─ code/      ProjectStatus, PaymentType, TransferType, RefundReason, RequestAction
│     │  ├─ error/     ErrorCode, CommonErrorCode, BusinessException, Constraints, ApiError, GlobalExceptionHandler
│     │  ├─ port/      TeamAuthorization, WalletService, PaymentService, LedgerService,
│     │  │             IdempotencyService, RefundService, TransferCause, TransferCommand
│     │  ├─ security/  SecurityConfig, SpaCsrfTokenRequestHandler, LoginMember, LoginMemberService
│     │  ├─ web/       PageResponse, RequestKeys, SpaWebConfig
│     │  └─ config/    SchedulingConfig, TxConfig, OpenApiConfig
│     ├─ member/ team/ project/        ← A
│     ├─ pledge/                       ← B (benefit 포함)
│     ├─ wallet/                       ← C (payment, ledger, idempotency, revenue)
│     └─ settle/                       ← D (closing, refund, settlement, delivery, ops, integrity)
│  └─ src/main/resources/
│     ├─ application.yml
│     └─ db/migration/  V1__baseline.sql(공통·수정 금지), V101__a_*(A), V201__b_*(B), V301__c_*(C), V401__d_*(D)
│  └─ src/test/java/kr/ac/dankook/launch/
│     ├─ support/  IntegrationTestSupport, Concurrency (C) / Fixtures (A)
│     └─ member|team|project|pledge|wallet|settle/ ... 각자
├─ frontend/
│  ├─ package.json, vite.config.ts, tsconfig*.json, index.html, .env.example   ← A
│  ├─ e2e/                                         ← C (Playwright)
│  └─ src/
│     ├─ main.tsx, index.css(테마)                  ← A
│     ├─ app/        router.tsx, queryClient.ts, providers.tsx           ← A
│     ├─ shared/                                    ← A (변경은 PR + 전원 리뷰)
│     │  ├─ api/     client.ts(axios), types.ts(ApiError, Page), errors.ts, idempotency.ts
│     │  ├─ auth/    useMe.ts, RequireAuth.tsx, RequireAdmin.tsx
│     │  ├─ layout/  PublicLayout.tsx, ManageLayout.tsx, AdminLayout.tsx
│     │  ├─ ui/      Button, Card, Badge, StatusBadge, Input, Textarea, Select, Field, Modal, ConfirmDialog,
│     │  │           Table, Tabs, Pagination, EmptyState, Spinner, ErrorBox, Money, DateTime, ProgressBar, Toast
│     │  └─ lib/     format.ts(금액·날짜·라벨), cn.ts
│     └─ features/
│        ├─ auth/ team/ project-manage/ admin-review/        ← A
│        ├─ explore/ pledge/ my-pledges/ benefit/             ← B
│        ├─ wallet/ admin-revenue/                            ← C
│        └─ rewards/ settlement/ admin-ops/                   ← D
│        (각 feature: api.ts(타입 + 호출 함수 + Query 훅), routes.tsx(라우트 배열), pages/, components/)
├─ ops/  db-roles.sql (C), backup.sh·restore.md (D)
└─ docs/physical-design/  물리적 설계서 원고 (14장)
```

### 3.1 협업 규칙
1. **쓰기 소유권**: 자기 소유 테이블만 INSERT/UPDATE/DELETE 한다. 남의 테이블 변경은 반드시 그 주인의 포트 인터페이스(6.3절)를 호출한다. 화면용 **읽기 전용 SELECT 조인은 누구나** 자유롭게 작성해도 된다. 예외는 딱 둘이며 요구사항상 한 트랜잭션이어야 해서 허용한다: ① D의 마감 판정이 `project.status·confirmed_amount·judged_at`을 갱신(D-01), ② D의 환불 완료가 `pledge.status = 'REFUNDED'`로 갱신(D-03).
2. **프론트 소유권**: 자기 `features/*` 폴더만 수정한다. 다른 feature의 컴포넌트·훅이 필요하면 그 feature의 `index.ts`에서 **export 된 것만** import한다(9.6절 교차 사용 목록). `shared/`·`app/`은 A 소유.
3. **마이그레이션**: `V1__baseline.sql`은 아무도 수정하지 않는다. 인덱스·뷰 추가는 자기 번호대(A=V101~, B=V201~, C=V301~, D=V401~)의 새 파일로 한다. 머지된 마이그레이션은 고치지 않는다.
4. **브랜치·PR**: `main` 보호. 브랜치명 `feat/B-03-pledge`처럼 역할·기능 ID 포함. 커밋 `[B-03] 후원 API·확인 화면`. PR은 다른 1명 이상 리뷰 후 squash merge. `common/`, `shared/`, `app/` 변경 PR은 전원 리뷰. CI(백엔드 테스트 + 프론트 `npm run build` + `npm run lint`) 통과 필수.
5. **막힘 처리**: 남의 API가 아직 없으면 그 API의 **요청·응답 타입(이 문서의 명세 그대로)으로 api.ts 함수를 먼저 쓰고**, 화면은 목 데이터로 개발한다. 남의 포트 구현이 없으면 인터페이스 기준으로 코드를 쓰고 단위 테스트는 Fake로 대신한다. 시그니처·응답 형식을 바꾸고 싶으면 직접 바꾸지 말고 주인에게 요청한다.
6. **완료 정의**: 백엔드 기능 + API 테스트 + 담당 TS 테스트 통과 + 정합성 SQL(10절) 0행 + **프론트 화면이 실제 API와 연결되어 13장 시연 시나리오의 자기 단계가 브라우저에서 동작** + 물리적 설계서 담당 섹션 원고.

## 4. 실행 환경 설정

### 4.1 `docker-compose.yml` (개발 DB)

```yaml
services:
  db:
    image: postgres:16
    environment:
      POSTGRES_DB: launch
      POSTGRES_USER: launch
      POSTGRES_PASSWORD: launch
      TZ: Asia/Seoul
      PGTZ: Asia/Seoul
    ports: ["5432:5432"]
    volumes: [launch-db:/var/lib/postgresql/data]
volumes:
  launch-db: {}
```

### 4.2 `backend/build.gradle` 의존성 (start.spring.io: Spring Boot 3.5.x, Java 21, Gradle-Groovy, group `kr.ac.dankook`, artifact `dan-launch`)

```groovy
dependencies {
    implementation 'org.springframework.boot:spring-boot-starter-web'
    implementation 'org.springframework.boot:spring-boot-starter-security'
    implementation 'org.springframework.boot:spring-boot-starter-jdbc'
    implementation 'org.springframework.boot:spring-boot-starter-validation'
    implementation 'org.flywaydb:flyway-core'
    implementation 'org.flywaydb:flyway-database-postgresql'
    implementation 'org.springdoc:springdoc-openapi-starter-webmvc-ui:2.8.+'
    runtimeOnly   'org.postgresql:postgresql'
    testImplementation 'org.springframework.boot:spring-boot-starter-test'
    testImplementation 'org.springframework.security:spring-security-test'
    testImplementation 'org.springframework.boot:spring-boot-testcontainers'
    testImplementation 'org.testcontainers:junit-jupiter'
    testImplementation 'org.testcontainers:postgresql'
}
// 배포용: 프론트 빌드 결과(frontend/dist)를 jar 의 static 으로 포함
processResources {
    from('../frontend/dist') { into 'static' }
}
```
Lombok은 쓰지 않는다(record 사용). springdoc 버전은 Spring Boot 3.5와 호환되는 2.8.x 최신을 쓴다.

### 4.3 `backend/src/main/resources/application.yml`

```yaml
spring:
  datasource:
    url: jdbc:postgresql://${DB_HOST:localhost}:5432/launch
    username: ${DB_USER:launch}
    password: ${DB_PASSWORD:launch}
    hikari:
      maximum-pool-size: 10
      connection-init-sql: SET lock_timeout = '5s'
  flyway:
    out-of-order: true          # 역할별 번호대 병합 순서가 섞여도 적용
  jackson:
    time-zone: Asia/Seoul
    serialization:
      write-dates-as-timestamps: false   # OffsetDateTime → "2026-12-02T16:04:00+09:00"
server:
  servlet:
    session:
      timeout: 60m
      cookie:
        same-site: lax
springdoc:
  swagger-ui:
    path: /swagger-ui.html
app:
  reg-fee: 10000
  default-fee-rate: 0.0600
  scheduler:
    enabled: true               # 테스트에서는 false
    delay-ms: 60000             # 요구사항 3.4: 1분 주기
  admin:
    email: admin@dankook.ac.kr
    password: admin1234!
  mail:
    mock-fail-marker: "+fail"   # 수신 이메일에 이 문자열이 있으면 1회차 모의 발송 실패
logging:
  level:
    kr.ac.dankook.launch: DEBUG
```
`src/test/resources/application-test.yml`: `app.scheduler.enabled: false`.

### 4.4 `frontend/vite.config.ts`

```ts
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';
import path from 'node:path';

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: { alias: { '@': path.resolve(__dirname, 'src') } },
  server: {
    port: 5173,
    proxy: { '/api': { target: 'http://localhost:8080', changeOrigin: false } },  // 같은 출처처럼 동작 → 쿠키·CSRF 그대로
  },
});
```
프론트 패키지: `react-router @tanstack/react-query axios react-hook-form zod @hookform/resolvers dayjs uuid clsx lucide-react` / 개발: `tailwindcss @tailwindcss/vite @types/uuid eslint prettier @playwright/test`.

### 4.5 개발 실행 순서
```
docker compose up -d                       # DB
cd backend && ./gradlew bootRun            # http://localhost:8080 (Flyway 자동 적용, 관리자 계정 자동 생성)
cd frontend && npm install && npm run dev  # http://localhost:5173  ← 브라우저는 여기로 접속
```

## 5. 물리 스키마 V1 — `backend/src/main/resources/db/migration/V1__baseline.sql`

아래 DDL은 스키마 설계서 v2.0을 PostgreSQL 16 물리 스키마로 옮긴 것이며 실제 PostgreSQL 16.15에서 적용·제약 위반 테스트까지 확인했다. **A가 Phase 0에 글자 그대로 커밋한다.**

```sql
-- =====================================================================
-- 단국 Launch 물리 스키마 V1 (PostgreSQL 16)
-- 근거: 스키마 설계서 v2.0 (19개 릴레이션), 요구사항 명세서 BR-01~BR-20, SIR-01~SIR-12
-- 이 파일은 팀 공통 기준이다. 내용 변경은 4명 합의 후 새 마이그레이션(V2 이상)으로만 한다.
-- =====================================================================

-- ---------- 공통: append-only 테이블 보호 트리거 함수 (BR-14, BR-15) ----------
CREATE OR REPLACE FUNCTION fn_forbid_modify() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% 은(는) 수정·삭제할 수 없는 이력 테이블입니다 (BR-14/BR-15)', TG_TABLE_NAME
        USING ERRCODE = 'P0001';
END;
$$;

-- =====================================================================
-- [A] 회원·개발팀·프로젝트
-- =====================================================================
CREATE TABLE member (
    member_id          BIGINT       GENERATED BY DEFAULT AS IDENTITY,
    email              VARCHAR(100) NOT NULL,
    password_hash      VARCHAR(100) NOT NULL,
    name               VARCHAR(30)  NOT NULL,
    department         VARCHAR(50),
    role               VARCHAR(10)  NOT NULL DEFAULT 'USER',
    privacy_consent_at TIMESTAMPTZ  NOT NULL,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_member PRIMARY KEY (member_id),
    CONSTRAINT uq_member_email UNIQUE (email),
    CONSTRAINT ck_member_email_lower CHECK (email = lower(email)),
    CONSTRAINT ck_member_role CHECK (role IN ('USER', 'ADMIN'))
);

CREATE TABLE team (
    team_id     BIGINT       GENERATED BY DEFAULT AS IDENTITY,
    name        VARCHAR(50)  NOT NULL,
    description VARCHAR(500),
    created_on  DATE         NOT NULL DEFAULT CURRENT_DATE,
    CONSTRAINT pk_team PRIMARY KEY (team_id)
);

CREATE TABLE team_member (
    team_id   BIGINT      NOT NULL,
    member_id BIGINT      NOT NULL,
    joined_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    role      VARCHAR(10) NOT NULL DEFAULT 'MEMBER',
    status    VARCHAR(10) NOT NULL DEFAULT 'ACTIVE',
    left_at   TIMESTAMPTZ,
    CONSTRAINT pk_team_member PRIMARY KEY (team_id, member_id, joined_at),
    CONSTRAINT fk_team_member_team   FOREIGN KEY (team_id)   REFERENCES team (team_id)     ON DELETE RESTRICT,
    CONSTRAINT fk_team_member_member FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT,
    CONSTRAINT ck_team_member_role   CHECK (role IN ('LEADER', 'MEMBER')),
    CONSTRAINT ck_team_member_status CHECK (status IN ('ACTIVE', 'LEFT')),
    CONSTRAINT ck_team_member_left   CHECK ((status = 'ACTIVE' AND left_at IS NULL)
                                         OR (status = 'LEFT'   AND left_at IS NOT NULL))
);
CREATE UNIQUE INDEX ux_team_member_active ON team_member (team_id, member_id) WHERE status = 'ACTIVE';                     -- BR-03
CREATE UNIQUE INDEX ux_team_member_leader ON team_member (team_id)            WHERE role = 'LEADER' AND status = 'ACTIVE'; -- BR-02
CREATE INDEX ix_team_member_member_active ON team_member (member_id)          WHERE status = 'ACTIVE';                     -- 내 팀 목록·권한 검사

CREATE TABLE project (
    project_id          BIGINT        GENERATED BY DEFAULT AS IDENTITY,
    team_id             BIGINT        NOT NULL,
    name                VARCHAR(100)  NOT NULL,
    tagline             VARCHAR(200)  NOT NULL,
    category            VARCHAR(20)   NOT NULL,
    image_url           VARCHAR(500)  NOT NULL,
    video_url           VARCHAR(500)  NOT NULL,
    demo_url            VARCHAR(500),
    problem_description TEXT          NOT NULL,
    progress_stage      VARCHAR(20)   NOT NULL,
    goal_amount         BIGINT        NOT NULL,
    start_at            TIMESTAMPTZ   NOT NULL,
    end_at              TIMESTAMPTZ   NOT NULL,
    release_due_date    DATE          NOT NULL,
    status              VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',
    benefit_policy      VARCHAR(20)   NOT NULL,
    fee_rate            NUMERIC(5, 4) NOT NULL DEFAULT 0.0600,
    confirmed_amount    BIGINT,
    judged_at           TIMESTAMPTZ,
    released_at         TIMESTAMPTZ,
    release_url         VARCHAR(500),
    CONSTRAINT pk_project PRIMARY KEY (project_id),
    CONSTRAINT fk_project_team FOREIGN KEY (team_id) REFERENCES team (team_id) ON DELETE RESTRICT,
    CONSTRAINT ck_project_period    CHECK (end_at > start_at AND end_at <= start_at + INTERVAL '1 year'),   -- BR-04
    CONSTRAINT ck_project_goal      CHECK (goal_amount > 0),
    CONSTRAINT ck_project_fee_rate  CHECK (fee_rate >= 0 AND fee_rate < 1),
    CONSTRAINT ck_project_category  CHECK (category IN ('DIGITAL', 'PERFORMANCE', 'PUBLICATION', 'EVENT')),
    CONSTRAINT ck_project_status    CHECK (status IN ('DRAFT', 'IN_REVIEW', 'REJECTED', 'APPROVED',
                                                      'ONGOING', 'SUCCEEDED', 'FAILED', 'RELEASED')),
    CONSTRAINT ck_project_policy    CHECK (benefit_policy IN ('CUMULATIVE', 'SINGLE')),                   -- BR-07
    CONSTRAINT ck_project_confirmed CHECK (confirmed_amount IS NULL OR confirmed_amount >= 0),
    CONSTRAINT ck_project_judged    CHECK ((status IN ('SUCCEEDED', 'FAILED', 'RELEASED')) = (judged_at IS NOT NULL)),
    CONSTRAINT ck_project_confirmed_set CHECK ((status IN ('SUCCEEDED', 'FAILED', 'RELEASED')) = (confirmed_amount IS NOT NULL)),
    CONSTRAINT ck_project_released  CHECK ((status = 'RELEASED') = (released_at IS NOT NULL))
) WITH (fillfactor = 80);
CREATE INDEX ix_project_team             ON project (team_id);
CREATE INDEX ix_project_ongoing_end      ON project (end_at)           WHERE status = 'ONGOING';   -- D-01 마감 후보
CREATE INDEX ix_project_ongoing_cat_end  ON project (category, end_at) WHERE status = 'ONGOING';   -- B-09 분류별 마감 임박순
CREATE INDEX ix_project_approved_start   ON project (start_at)         WHERE status = 'APPROVED';  -- A-09 모집 시작 후보

CREATE TABLE review (
    project_id   BIGINT       NOT NULL,
    review_round INTEGER      NOT NULL,
    requested_by BIGINT       NOT NULL,
    requested_at TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewer_id  BIGINT,
    decision     VARCHAR(10),
    reason       VARCHAR(500),
    decided_at   TIMESTAMPTZ,
    CONSTRAINT pk_review PRIMARY KEY (project_id, review_round),
    CONSTRAINT fk_review_project   FOREIGN KEY (project_id)   REFERENCES project (project_id) ON DELETE RESTRICT,
    CONSTRAINT fk_review_requester FOREIGN KEY (requested_by) REFERENCES member (member_id)   ON DELETE RESTRICT,
    CONSTRAINT fk_review_reviewer  FOREIGN KEY (reviewer_id)  REFERENCES member (member_id)   ON DELETE RESTRICT,
    CONSTRAINT ck_review_round     CHECK (review_round > 0),
    CONSTRAINT ck_review_decision  CHECK (decision IS NULL OR decision IN ('APPROVED', 'REVISION', 'REJECTED')),
    CONSTRAINT ck_review_decided   CHECK ((decision IS NULL) = (reviewer_id IS NULL)
                                      AND (decision IS NULL) = (decided_at IS NULL)),
    CONSTRAINT ck_review_reason    CHECK (decision IS NULL OR decision = 'APPROVED' OR reason IS NOT NULL)
);
CREATE UNIQUE INDEX ux_review_pending   ON review (project_id)   WHERE decision IS NULL;  -- 프로젝트당 대기 심사 1건 (TS-12 보조)
CREATE INDEX        ix_review_pending_at ON review (requested_at) WHERE decision IS NULL;  -- 심사 대기 목록 요청일순

CREATE TABLE notice (
    notice_id  BIGINT       GENERATED BY DEFAULT AS IDENTITY,
    project_id BIGINT       NOT NULL,
    author_id  BIGINT       NOT NULL,
    title      VARCHAR(100) NOT NULL,
    body       TEXT         NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_notice PRIMARY KEY (notice_id),
    CONSTRAINT fk_notice_project FOREIGN KEY (project_id) REFERENCES project (project_id) ON DELETE RESTRICT,
    CONSTRAINT fk_notice_author  FOREIGN KEY (author_id)  REFERENCES member (member_id)   ON DELETE RESTRICT
);
CREATE INDEX ix_notice_project_created ON notice (project_id, created_at DESC);

-- =====================================================================
-- [B] 혜택 그룹·후원
-- =====================================================================
CREATE TABLE benefit (
    project_id  BIGINT        NOT NULL,
    min_amount  BIGINT        NOT NULL,
    name        VARCHAR(50)   NOT NULL,
    description VARCHAR(1000) NOT NULL,
    capacity    INTEGER,
    remaining   INTEGER,
    CONSTRAINT pk_benefit PRIMARY KEY (project_id, min_amount),                                   -- BR-05
    CONSTRAINT fk_benefit_project FOREIGN KEY (project_id) REFERENCES project (project_id) ON DELETE RESTRICT,
    CONSTRAINT ck_benefit_min_amount CHECK (min_amount > 0),
    CONSTRAINT ck_benefit_capacity   CHECK ((capacity IS NULL AND remaining IS NULL)
                                         OR (capacity > 0 AND remaining BETWEEN 0 AND capacity)) -- BR-08
) WITH (fillfactor = 80);

CREATE TABLE pledge (
    pledge_id   BIGINT      GENERATED BY DEFAULT AS IDENTITY,
    member_id   BIGINT      NOT NULL,
    project_id  BIGINT      NOT NULL,
    amount      BIGINT      NOT NULL,
    status      VARCHAR(10) NOT NULL DEFAULT 'PAID',
    pledged_at  TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    canceled_at TIMESTAMPTZ,
    CONSTRAINT pk_pledge PRIMARY KEY (pledge_id),
    CONSTRAINT uq_pledge_pledge_project UNIQUE (pledge_id, project_id),
    CONSTRAINT fk_pledge_member  FOREIGN KEY (member_id)  REFERENCES member (member_id)   ON DELETE RESTRICT,
    CONSTRAINT fk_pledge_project FOREIGN KEY (project_id) REFERENCES project (project_id) ON DELETE RESTRICT,
    CONSTRAINT ck_pledge_amount   CHECK (amount >= 1000),                                         -- BR-06
    CONSTRAINT ck_pledge_status   CHECK (status IN ('PAID', 'CANCELED', 'REFUNDED')),
    CONSTRAINT ck_pledge_canceled CHECK ((status = 'CANCELED') = (canceled_at IS NOT NULL))
);
CREATE INDEX ix_pledge_project_status ON pledge (project_id, status) INCLUDE (amount);  -- 유효 후원액 SUM: index-only scan
CREATE INDEX ix_pledge_member_pledged ON pledge (member_id, pledged_at DESC);           -- B-08 내 후원 최신순

CREATE TABLE pledge_benefit (
    pledge_id  BIGINT      NOT NULL,
    project_id BIGINT      NOT NULL,
    min_amount BIGINT      NOT NULL,
    status     VARCHAR(10) NOT NULL DEFAULT 'GRANTED',
    CONSTRAINT pk_pledge_benefit PRIMARY KEY (pledge_id, project_id, min_amount),
    CONSTRAINT fk_pledge_benefit_pledge  FOREIGN KEY (pledge_id, project_id)  REFERENCES pledge (pledge_id, project_id)   ON DELETE RESTRICT,
    CONSTRAINT fk_pledge_benefit_benefit FOREIGN KEY (project_id, min_amount) REFERENCES benefit (project_id, min_amount) ON DELETE RESTRICT,
    CONSTRAINT ck_pledge_benefit_status CHECK (status IN ('GRANTED', 'CANCELED'))
);
CREATE INDEX ix_pledge_benefit_group ON pledge_benefit (project_id, min_amount) WHERE status = 'GRANTED';  -- D-07 혜택별 후원자

-- =====================================================================
-- [C] 지갑·결제·원장
-- =====================================================================
CREATE TABLE wallet (
    wallet_id  BIGINT      GENERATED BY DEFAULT AS IDENTITY,
    owner_type VARCHAR(10) NOT NULL,
    member_id  BIGINT,
    project_id BIGINT,
    balance    BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT pk_wallet PRIMARY KEY (wallet_id),
    CONSTRAINT uq_wallet_member  UNIQUE (member_id),
    CONSTRAINT uq_wallet_project UNIQUE (project_id),
    CONSTRAINT fk_wallet_member  FOREIGN KEY (member_id)  REFERENCES member (member_id)   ON DELETE RESTRICT,
    CONSTRAINT fk_wallet_project FOREIGN KEY (project_id) REFERENCES project (project_id) ON DELETE RESTRICT,
    CONSTRAINT ck_wallet_balance CHECK (balance >= 0),                                            -- BR-09
    CONSTRAINT ck_wallet_owner_type CHECK (owner_type IN ('MEMBER', 'PROJECT', 'PLATFORM')),
    CONSTRAINT ck_wallet_owner CHECK (
           (owner_type = 'MEMBER'   AND member_id IS NOT NULL AND project_id IS NULL)
        OR (owner_type = 'PROJECT'  AND project_id IS NOT NULL AND member_id IS NULL)
        OR (owner_type = 'PLATFORM' AND member_id IS NULL AND project_id IS NULL))
) WITH (fillfactor = 80);
CREATE UNIQUE INDEX ux_wallet_platform ON wallet ((1)) WHERE owner_type = 'PLATFORM';           -- 플랫폼 지갑 1개

CREATE TABLE payment (
    payment_id BIGINT      GENERATED BY DEFAULT AS IDENTITY,
    member_id  BIGINT      NOT NULL,
    type       VARCHAR(10) NOT NULL,
    amount     BIGINT      NOT NULL,
    project_id BIGINT,
    pledge_id  BIGINT,
    paid_at    TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_payment PRIMARY KEY (payment_id),
    CONSTRAINT uq_payment_pledge UNIQUE (pledge_id),
    CONSTRAINT fk_payment_member  FOREIGN KEY (member_id)  REFERENCES member (member_id)   ON DELETE RESTRICT,
    CONSTRAINT fk_payment_project FOREIGN KEY (project_id) REFERENCES project (project_id) ON DELETE RESTRICT,
    CONSTRAINT fk_payment_pledge  FOREIGN KEY (pledge_id)  REFERENCES pledge (pledge_id)   ON DELETE RESTRICT,
    CONSTRAINT ck_payment_amount CHECK (amount > 0),
    CONSTRAINT ck_payment_type   CHECK (type IN ('CHARGE', 'PLEDGE', 'REG_FEE')),
    CONSTRAINT ck_payment_target CHECK (
           (type = 'CHARGE'  AND project_id IS NULL     AND pledge_id IS NULL AND amount BETWEEN 1000 AND 500000)
        OR (type = 'PLEDGE'  AND pledge_id IS NOT NULL  AND project_id IS NULL)
        OR (type = 'REG_FEE' AND project_id IS NOT NULL AND pledge_id IS NULL AND amount = 10000))
);
CREATE UNIQUE INDEX ux_payment_reg_fee ON payment (project_id) WHERE type = 'REG_FEE';          -- BR-10
CREATE INDEX ix_payment_member_paid ON payment (member_id, paid_at DESC);

CREATE TABLE request_key (
    request_key VARCHAR(64) NOT NULL,
    member_id   BIGINT      NOT NULL,
    action      VARCHAR(20) NOT NULL,
    status      VARCHAR(12) NOT NULL DEFAULT 'PROCESSING',
    result_type VARCHAR(20),
    result_id   BIGINT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_request_key PRIMARY KEY (request_key),
    CONSTRAINT fk_request_key_member FOREIGN KEY (member_id) REFERENCES member (member_id) ON DELETE RESTRICT,
    CONSTRAINT ck_request_key_action CHECK (action IN ('CHARGE', 'PLEDGE', 'CANCEL')),
    CONSTRAINT ck_request_key_status CHECK (status IN ('PROCESSING', 'SUCCEEDED', 'FAILED'))
);
CREATE INDEX ix_request_key_member_created ON request_key (member_id, created_at);

-- =====================================================================
-- [D] 마감·환불·정산·리워드
-- =====================================================================
CREATE TABLE job (
    job_id          BIGINT      GENERATED BY DEFAULT AS IDENTITY,
    project_id      BIGINT      NOT NULL,
    job_type        VARCHAR(10) NOT NULL,
    status          VARCHAR(20) NOT NULL DEFAULT 'RUNNING',
    target_count    INTEGER     NOT NULL DEFAULT 0,
    completed_count INTEGER     NOT NULL DEFAULT 0,
    failed_count    INTEGER     NOT NULL DEFAULT 0,
    started_at      TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ended_at        TIMESTAMPTZ,
    CONSTRAINT pk_job PRIMARY KEY (job_id),
    CONSTRAINT fk_job_project FOREIGN KEY (project_id) REFERENCES project (project_id) ON DELETE RESTRICT,
    CONSTRAINT ck_job_type   CHECK (job_type IN ('CLOSE', 'REFUND', 'SETTLE')),
    CONSTRAINT ck_job_status CHECK (status IN ('RUNNING', 'DONE', 'PARTIAL_FAIL')),
    CONSTRAINT ck_job_counts CHECK (target_count >= 0 AND completed_count >= 0 AND failed_count >= 0
                                    AND completed_count + failed_count <= target_count),
    CONSTRAINT ck_job_ended  CHECK ((status = 'RUNNING') = (ended_at IS NULL))
);
CREATE INDEX ix_job_project_started ON job (project_id, started_at DESC);

CREATE TABLE refund (
    refund_id     BIGINT       GENERATED BY DEFAULT AS IDENTITY,
    payment_id    BIGINT       NOT NULL,
    amount        BIGINT       NOT NULL,
    reason        VARCHAR(20)  NOT NULL,
    status        VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    attempt_count INTEGER      NOT NULL DEFAULT 0,
    last_error    VARCHAR(500),
    completed_at  TIMESTAMPTZ,
    CONSTRAINT pk_refund PRIMARY KEY (refund_id),
    CONSTRAINT uq_refund_payment UNIQUE (payment_id),                                             -- BR-11
    CONSTRAINT fk_refund_payment FOREIGN KEY (payment_id) REFERENCES payment (payment_id) ON DELETE RESTRICT,
    CONSTRAINT ck_refund_amount  CHECK (amount > 0),
    CONSTRAINT ck_refund_reason  CHECK (reason IN ('CANCEL', 'FUNDING_FAILED', 'REVIEW_REJECTED')),
    CONSTRAINT ck_refund_status  CHECK (status IN ('PENDING', 'DONE', 'FAILED')),
    CONSTRAINT ck_refund_attempt CHECK (attempt_count >= 0),
    CONSTRAINT ck_refund_done    CHECK ((status = 'DONE') = (completed_at IS NOT NULL))
);
CREATE INDEX ix_refund_open ON refund (status) WHERE status IN ('PENDING', 'FAILED');

CREATE TABLE settlement (
    settlement_id       BIGINT        GENERATED BY DEFAULT AS IDENTITY,
    project_id          BIGINT        NOT NULL,
    recipient_member_id BIGINT,
    gross_amount        BIGINT        NOT NULL,
    fee_rate            NUMERIC(5, 4) NOT NULL DEFAULT 0.0600,
    fee_amount          BIGINT        NOT NULL,
    net_amount          BIGINT        NOT NULL,
    status              VARCHAR(10)   NOT NULL DEFAULT 'PENDING',
    paid_at             TIMESTAMPTZ,
    last_error          VARCHAR(500),
    CONSTRAINT pk_settlement PRIMARY KEY (settlement_id),
    CONSTRAINT uq_settlement_project UNIQUE (project_id),                                         -- BR-12
    CONSTRAINT fk_settlement_project   FOREIGN KEY (project_id)          REFERENCES project (project_id) ON DELETE RESTRICT,
    CONSTRAINT fk_settlement_recipient FOREIGN KEY (recipient_member_id) REFERENCES member (member_id)   ON DELETE RESTRICT,
    CONSTRAINT ck_settlement_amounts CHECK (gross_amount > 0 AND fee_amount >= 0 AND net_amount >= 0
                                            AND fee_amount + net_amount = gross_amount
                                            AND fee_amount = FLOOR(gross_amount * fee_rate)),
    CONSTRAINT ck_settlement_status CHECK (status IN ('PENDING', 'PAID', 'FAILED')),
    CONSTRAINT ck_settlement_paid   CHECK ((status = 'PAID') = (paid_at IS NOT NULL)
                                       AND (status <> 'PAID' OR recipient_member_id IS NOT NULL))
);
CREATE INDEX ix_settlement_open ON settlement (status) WHERE status IN ('PENDING', 'FAILED');

CREATE TABLE settlement_item (
    settlement_id   BIGINT NOT NULL,
    payment_id      BIGINT NOT NULL,
    included_amount BIGINT NOT NULL,
    CONSTRAINT pk_settlement_item PRIMARY KEY (settlement_id, payment_id),
    CONSTRAINT uq_settlement_item_payment UNIQUE (payment_id),   -- 한 후원 결제는 한 정산에만 포함
    CONSTRAINT fk_settlement_item_settlement FOREIGN KEY (settlement_id) REFERENCES settlement (settlement_id) ON DELETE RESTRICT,
    CONSTRAINT fk_settlement_item_payment    FOREIGN KEY (payment_id)    REFERENCES payment (payment_id)       ON DELETE RESTRICT,
    CONSTRAINT ck_settlement_item_amount CHECK (included_amount > 0)
);

-- transfer 는 refund·settlement 를 참조하므로 그 뒤에 만든다 (소유: C)
CREATE TABLE transfer (
    transfer_id    BIGINT      GENERATED BY DEFAULT AS IDENTITY,
    type           VARCHAR(10) NOT NULL,
    amount         BIGINT      NOT NULL,
    occurred_at    TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    from_wallet_id BIGINT,
    to_wallet_id   BIGINT      NOT NULL,
    payment_id     BIGINT,
    refund_id      BIGINT,
    settlement_id  BIGINT,
    CONSTRAINT pk_transfer PRIMARY KEY (transfer_id),
    CONSTRAINT uq_transfer_payment UNIQUE (payment_id),
    CONSTRAINT uq_transfer_refund  UNIQUE (refund_id),
    CONSTRAINT fk_transfer_from       FOREIGN KEY (from_wallet_id) REFERENCES wallet (wallet_id)         ON DELETE RESTRICT,
    CONSTRAINT fk_transfer_to         FOREIGN KEY (to_wallet_id)   REFERENCES wallet (wallet_id)         ON DELETE RESTRICT,
    CONSTRAINT fk_transfer_payment    FOREIGN KEY (payment_id)     REFERENCES payment (payment_id)       ON DELETE RESTRICT,
    CONSTRAINT fk_transfer_refund     FOREIGN KEY (refund_id)      REFERENCES refund (refund_id)         ON DELETE RESTRICT,
    CONSTRAINT fk_transfer_settlement FOREIGN KEY (settlement_id)  REFERENCES settlement (settlement_id) ON DELETE RESTRICT,
    CONSTRAINT ck_transfer_amount    CHECK (amount > 0),
    CONSTRAINT ck_transfer_type      CHECK (type IN ('CHARGE', 'PLEDGE', 'REG_FEE', 'REFUND', 'FEE', 'PAYOUT')),
    CONSTRAINT ck_transfer_direction CHECK (from_wallet_id IS DISTINCT FROM to_wallet_id),
    CONSTRAINT ck_transfer_charge    CHECK ((type = 'CHARGE') = (from_wallet_id IS NULL)),
    CONSTRAINT ck_transfer_cause     CHECK (
           (type IN ('CHARGE', 'PLEDGE', 'REG_FEE') AND payment_id IS NOT NULL AND refund_id IS NULL     AND settlement_id IS NULL)
        OR (type = 'REFUND'                         AND refund_id IS NOT NULL  AND payment_id IS NULL    AND settlement_id IS NULL)
        OR (type IN ('FEE', 'PAYOUT')               AND settlement_id IS NOT NULL AND payment_id IS NULL AND refund_id IS NULL))
);
CREATE UNIQUE INDEX ux_transfer_settlement_type ON transfer (settlement_id, type) WHERE settlement_id IS NOT NULL; -- 정산당 FEE·PAYOUT 각 1건
CREATE INDEX ix_transfer_from_wallet ON transfer (from_wallet_id, transfer_id) WHERE from_wallet_id IS NOT NULL;
CREATE INDEX ix_transfer_to_wallet   ON transfer (to_wallet_id, transfer_id);
CREATE TRIGGER tg_transfer_append_only BEFORE UPDATE OR DELETE ON transfer
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modify();                                             -- BR-14

CREATE TABLE delivery (
    delivery_id  BIGINT       GENERATED BY DEFAULT AS IDENTITY,
    pledge_id    BIGINT       NOT NULL,
    project_id   BIGINT       NOT NULL,
    min_amount   BIGINT       NOT NULL,
    method       VARCHAR(10)  NOT NULL,
    code_url     VARCHAR(500),
    memo         VARCHAR(500),
    status       VARCHAR(12)  NOT NULL,
    delivered_by BIGINT       NOT NULL,
    delivered_at TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_delivery PRIMARY KEY (delivery_id),
    CONSTRAINT uq_delivery_pledge_benefit UNIQUE (pledge_id, project_id, min_amount),            -- BR-13
    CONSTRAINT fk_delivery_pledge_benefit FOREIGN KEY (pledge_id, project_id, min_amount)
        REFERENCES pledge_benefit (pledge_id, project_id, min_amount) ON DELETE RESTRICT,
    CONSTRAINT fk_delivery_member FOREIGN KEY (delivered_by) REFERENCES member (member_id) ON DELETE RESTRICT,
    CONSTRAINT ck_delivery_method_status CHECK (
           (method = 'EMAIL'  AND status IN ('SENT', 'FAILED'))
        OR (method = 'DIRECT' AND status = 'DIRECT_DONE'))
);
CREATE INDEX ix_delivery_group_status ON delivery (project_id, min_amount, status);

CREATE TABLE email_log (
    delivery_id     BIGINT       NOT NULL,
    attempt_no      INTEGER      NOT NULL,
    recipient_email VARCHAR(100) NOT NULL,
    subject         VARCHAR(200) NOT NULL,
    body            TEXT         NOT NULL,
    result          VARCHAR(10)  NOT NULL,
    sent_at         TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_email_log PRIMARY KEY (delivery_id, attempt_no),
    CONSTRAINT fk_email_log_delivery FOREIGN KEY (delivery_id) REFERENCES delivery (delivery_id) ON DELETE RESTRICT,
    CONSTRAINT ck_email_log_attempt CHECK (attempt_no > 0),
    CONSTRAINT ck_email_log_result  CHECK (result IN ('SUCCESS', 'FAILED'))
);
CREATE TRIGGER tg_email_log_append_only BEFORE UPDATE OR DELETE ON email_log
    FOR EACH ROW EXECUTE FUNCTION fn_forbid_modify();                                             -- BR-15

-- ---------- 초기 데이터: 플랫폼 지갑 1개 ----------
INSERT INTO wallet (owner_type, balance) VALUES ('PLATFORM', 0);
```

### 5.1 논리 설계(스키마 설계서 v2.0) 대비 물리 단계에서 추가·확정한 결정

| 구분 | 결정 | 근거 |
|---|---|---|
| 추가 CHECK | `ck_member_email_lower` (이메일은 소문자로 정규화해 저장) | BR-01 대소문자 우회 가입 방지 |
| 추가 CHECK | `ck_project_judged`, `ck_project_confirmed_set`, `ck_project_released` | 판정·출시 상태와 일시 컬럼의 일치 |
| 추가 CHECK | `ck_review_decided`, `ck_review_reason` (보완·반려는 사유 필수) | A-07 |
| 추가 부분 UNIQUE | `ux_review_pending` (프로젝트당 결정 대기 심사 1건) | TS-12 동시 심사 요청 2차 방어 |
| CHECK 구체화 | `ck_payment_target`: CHARGE는 1,000~500,000원, REG_FEE는 정확히 10,000원, PLEDGE는 pledge_id만 (project_id는 NULL, 후원→프로젝트 경로로 찾음) | C-02, BR-10 |
| CHECK 구체화 | `ck_transfer_cause`: 유형별 원인 FK 조합 1개만 | 원장 원인 추적 (SIR-09) |
| 추가 부분 UNIQUE | `ux_transfer_settlement_type` (정산당 FEE 1건·PAYOUT 1건) | D-06 "한 번만 지급" 2차 방어 |
| 추가 UNIQUE | `uq_settlement_item_payment` (후원 결제는 하나의 정산에만 포함) | 이중 정산 방지 |
| 추가 CHECK | `ck_job_ended`, `ck_settlement_paid`, `ck_refund_done` | 상태와 일시 컬럼 일치 |
| 트리거 | `tg_transfer_append_only`, `tg_email_log_append_only` (UPDATE·DELETE 시 예외) | BR-14, BR-15를 애플리케이션 실수로도 깨지 못하게 |
| 저장 매개변수 | `project`, `benefit`, `wallet`에 `fillfactor = 80` | 잔액·남은 자리·상태가 자주 UPDATE되는 행. HOT 업데이트로 인덱스 갱신·블로트 감소 |
| 부분 인덱스 | `ix_project_ongoing_end`, `ix_project_ongoing_cat_end`, `ix_project_approved_start`, `ix_review_pending_at`, `ix_pledge_benefit_group`, `ix_refund_open`, `ix_settlement_open`, `ix_transfer_from_wallet` | 조회 대상 상태만 색인해 크기 축소 |
| 커버링 인덱스 | `ix_pledge_project_status INCLUDE (amount)` | 유효 후원액 SUM을 index-only scan으로 |
| 표현식 UNIQUE | `ux_wallet_platform ON wallet((1)) WHERE owner_type='PLATFORM'` | 플랫폼 지갑 1개 |
| DRAFT 저장 | project의 NOT NULL 컬럼은 작성 중 저장에도 필수 (스키마 설계서 그대로) | 심사 요청 시 검사(A-05)는 혜택 그룹 1개 이상·기간 규칙 등 추가 항목 |
| 혜택 그룹 편집 | DRAFT에서는 benefit 행을 지우고 다시 넣는 방식으로 수정(PK에 min_amount 포함). 후원이 붙은 뒤에는 FK RESTRICT로 삭제 불가 | BR-05, BR-18 |

## 6. 백엔드 공통 코드 (A가 Phase 0에 그대로 커밋)

패키지 루트는 `kr.ac.dankook.launch`. 아래 코드는 시그니처 계약이므로 이름·타입을 바꾸지 않는다.

### 6.1 코드 enum — `common/code`

```java
public enum ProjectStatus { DRAFT, IN_REVIEW, REJECTED, APPROVED, ONGOING, SUCCEEDED, FAILED, RELEASED }
public enum PaymentType   { CHARGE, PLEDGE, REG_FEE }
public enum TransferType  { CHARGE, PLEDGE, REG_FEE, REFUND, FEE, PAYOUT }
public enum RefundReason  { CANCEL, FUNDING_FAILED, REVIEW_REJECTED }
public enum RequestAction { CHARGE, PLEDGE, CANCEL }
```
그 외 상태 코드는 각자 패키지에 enum으로 두고, DB와 JSON에는 `name()` 문자열(영문 대문자)로 주고받는다. 한국어 라벨은 프론트 `format.ts`가 담당한다.

### 6.2 오류 처리 — `common/error`

```java
public interface ErrorCode {
    String name();          // enum 상수 이름. 20자 이하 (request_key.result_type 에 저장)
    HttpStatus status();
    String message();       // 사용자에게 보여줄 한국어 문장
}

public enum CommonErrorCode implements ErrorCode {
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값을 확인해 주세요."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "대상을 찾을 수 없습니다."),
    INVALID_STATE(HttpStatus.CONFLICT, "현재 상태에서는 처리할 수 없습니다."),
    BUSY(HttpStatus.SERVICE_UNAVAILABLE, "요청이 몰려 처리하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    REQUEST_KEY_MISMATCH(HttpStatus.BAD_REQUEST, "잘못된 요청 키입니다."),
    REQUEST_IN_PROGRESS(HttpStatus.CONFLICT, "같은 요청을 처리하는 중입니다.");
    // 생성자·getter 생략
}

public class BusinessException extends RuntimeException {
    private final ErrorCode code;
    private final Map<String, Object> details;      // 예: BENEFIT_CHANGED 일 때 새 혜택 목록
    public BusinessException(ErrorCode code) { this(code, Map.of()); }
    public BusinessException(ErrorCode code, Map<String, Object> details) { super(code.message()); this.code = code; this.details = details; }
    public ErrorCode code() { return code; }
    public Map<String, Object> details() { return details; }
}

/** 모든 오류 응답 본문 */
public record ApiError(String code, String message, Map<String, Object> details, Map<String, String> fieldErrors) {}

/** DataIntegrityViolationException 에서 위반한 제약(또는 부분 UNIQUE 인덱스) 이름을 판별 */
public final class Constraints {
    public static boolean violated(DataAccessException e, String constraintName) {
        Throwable t = e;
        while (t != null) {
            if (t instanceof org.postgresql.util.PSQLException p && p.getServerErrorMessage() != null
                    && constraintName.equals(p.getServerErrorMessage().getConstraint())) return true;
            t = t.getCause();
        }
        return false;
    }
}
```

`GlobalExceptionHandler`(`@RestControllerAdvice`, A 작성) — **모든 오류는 JSON `ApiError`로 응답**한다.

| 예외 | HTTP | code |
|---|---|---|
| `BusinessException` | `code.status()` | `code.name()`, `details` 포함 |
| `MethodArgumentNotValidException`, `ConstraintViolationException`, `HttpMessageNotReadableException` | 400 | `INVALID_INPUT`, `fieldErrors` = {필드명: 메시지} |
| `CannotAcquireLockException`, `PessimisticLockingFailureException`, `DeadlockLoserDataAccessException` | 503 | `BUSY` |
| 인증 없음(Security EntryPoint) | 401 | `UNAUTHORIZED` |
| 권한 없음(Security AccessDenied) | 403 | `FORBIDDEN` |
| 그 밖의 예외 | 500 | `INTERNAL_ERROR` + 로그 |

여러 역할이 서로 참조하는 오류 코드 (각 주인이 자기 enum에 정의, 프론트도 이 이름으로 분기):

| enum (주인) | 상수 | HTTP | 메시지 |
|---|---|---|---|
| `AuthErrorCode` (A) | `INVALID_CREDENTIALS` | 401 | 이메일 또는 비밀번호가 올바르지 않습니다. |
| `AuthErrorCode` (A) | `EMAIL_DUPLICATED` | 409 | 이미 가입된 이메일입니다. |
| `ProjectErrorCode` (A) | `PROJECT_FIELD_LOCKED` | 409 | 현재 상태에서는 수정할 수 없는 항목이 있습니다. (details.fields) |
| `ProjectErrorCode` (A) | `REVIEW_INCOMPLETE` | 422 | 심사 요청 전에 채워야 할 항목이 있습니다. (details.missing) |
| `WalletErrorCode` (C) | `INSUFFICIENT_BALANCE` | 409 | 잔액이 부족합니다. 충전 후 다시 시도해 주세요. (details.balance) |
| `WalletErrorCode` (C) | `CHARGE_OUT_OF_RANGE` | 400 | 충전은 1회 1,000원 이상 500,000원 이하입니다. |
| `PledgeErrorCode` (B) | `PROJECT_NOT_OPEN` | 409 | 모집 중인 프로젝트가 아니거나 모집이 종료되었습니다. |
| `PledgeErrorCode` (B) | `BENEFIT_CHANGED` | 409 | 선착순 마감으로 받을 혜택이 바뀌었습니다. 다시 확인해 주세요. (details.preview) |
| `PledgeErrorCode` (B) | `PLEDGE_NOT_CANCELABLE` | 409 | 취소할 수 없는 후원입니다. |
| `SettleErrorCode` (D) | `ALREADY_REFUNDED` | 409 | 이미 환불이 등록된 결제입니다. |
| `SettleErrorCode` (D) | `REWARD_NOT_ALLOWED` | 409 | 펀딩 성공 후 이용할 수 있습니다. |

### 6.3 포트 인터페이스 — `common/port` (역할 간 계약)

```java
/** 구현: A. 팀 권한은 화면이 아니라 서버에서 '현재 이 팀의 ACTIVE 팀원인가, 역할은 무엇인가'로 판단 (요구사항 5.4) */
public interface TeamAuthorization {
    void requireActiveMember(long memberId, long teamId);       // 아니면 BusinessException(FORBIDDEN)
    void requireLeader(long memberId, long teamId);             // ACTIVE LEADER 아니면 FORBIDDEN
    long requireProjectMember(long memberId, long projectId);   // 프로젝트 소속 팀의 ACTIVE 팀원 확인, teamId 반환 (프로젝트 없으면 NOT_FOUND)
    long requireProjectLeader(long memberId, long projectId);   // 프로젝트 소속 팀의 ACTIVE LEADER 확인, teamId 반환
    long currentLeaderOf(long teamId);                          // 현재 ACTIVE LEADER 의 member_id (정산 수령인 결정용)
    boolean isActiveMember(long memberId, long teamId);         // 화면 표시 분기용 (예외 없음)
    Optional<String> roleInProject(long memberId, long projectId); // "LEADER"|"MEMBER"|empty — 응답의 myRole 필드용
}

/** 구현: C */
public interface WalletService {
    long createMemberWallet(long memberId);     // @Transactional(MANDATORY). C-01: 회원가입 트랜잭션 안에서 A가 호출
    long createProjectWallet(long projectId);   // @Transactional(MANDATORY). A-09: 이미 있으면 기존 id 반환
    long memberWalletId(long memberId);
    long projectWalletId(long projectId);
    long platformWalletId();
    long balanceOf(long walletId);              // 잠금 없는 조회 (화면 표시용)
}

/** 구현: C */
public interface PaymentService {
    /** @Transactional(MANDATORY). 유형별 대상 FK 조합 검증 후 INSERT, payment_id 반환.
     *  CHARGE: projectId=null, pledgeId=null / PLEDGE: pledgeId만 / REG_FEE: projectId만, amount=10000 */
    long create(long memberId, PaymentType type, long amount, Long projectId, Long pledgeId);
}

/** 구현: C. 모든 잔액 변경은 이 서비스로만 한다 (C-03). 호출자는 지갑을 직접 잠그거나 UPDATE 하지 않는다 */
public interface LedgerService {
    /** @Transactional(MANDATORY). 관련 지갑을 wallet_id 오름차순 FOR UPDATE → 출금 조건부 UPDATE
     *  (balance >= amount, 0행이면 BusinessException(INSUFFICIENT_BALANCE)) → 입금 UPDATE → transfer INSERT.
     *  CHARGE 는 fromWalletId = null. transfer_id 반환 */
    long move(TransferType type, Long fromWalletId, long toWalletId, long amount, TransferCause cause);
    /** @Transactional(MANDATORY). 여러 이동(정산의 FEE+PAYOUT)을 한 번에. 관련 지갑 전체를 먼저 id 오름차순으로 잠근다 */
    List<Long> moveAll(List<TransferCommand> commands);
}

public record TransferCause(Long paymentId, Long refundId, Long settlementId) {
    public static TransferCause payment(long id)    { return new TransferCause(id, null, null); }
    public static TransferCause refund(long id)     { return new TransferCause(null, id, null); }
    public static TransferCause settlement(long id) { return new TransferCause(null, null, id); }
}
public record TransferCommand(TransferType type, Long fromWalletId, long toWalletId, long amount, TransferCause cause) {}

/** 구현: C. 충전·후원·후원 취소의 재전송을 한 번만 처리 (C-05, SIR-12) */
public interface IdempotencyService {
    /** @Transactional(MANDATORY). 업무 트랜잭션의 첫 문장. 선점 성공 → empty / 처리된 키 → 저장된 결과 / 다른 회원·action → REQUEST_KEY_MISMATCH */
    Optional<StoredResult> acquire(String requestKey, long memberId, RequestAction action);
    /** @Transactional(MANDATORY). 업무 트랜잭션의 마지막 문장. status=SUCCEEDED */
    void succeed(String requestKey, String resultType, long resultId);
    /** @Transactional(REQUIRES_NEW). 업무 트랜잭션이 BusinessException 으로 롤백된 뒤 호출. status=FAILED, result_type=오류코드 */
    void recordFailure(String requestKey, long memberId, RequestAction action, String errorCode);

    record StoredResult(String status, String resultType, Long resultId) {
        public boolean succeeded() { return "SUCCEEDED".equals(status); }
    }
}

/** 구현: D. 후원 취소(B-07), 심사 반려 등록비 반환(A-08)에서 호출 */
public interface RefundService {
    /** @Transactional(MANDATORY). refund INSERT(PENDING) → 원결제 유형에 맞는 지갑 사이 REFUND 이동 → refund DONE.
     *  PLEDGE 결제: 프로젝트 보관 지갑 → 결제 회원 지갑 / REG_FEE 결제: 플랫폼 지갑 → 원납부자 지갑.
     *  같은 결제에 환불이 이미 있으면 BusinessException(ALREADY_REFUNDED). refund_id 반환 */
    long refundImmediately(long paymentId, RefundReason reason);
}
```

### 6.4 보안·로그인 — `common/security` (세션 + CSRF 쿠키, SPA용)

```java
/** principal. 컨트롤러에서 @AuthenticationPrincipal LoginMember me 로 받는다 */
public class LoginMember implements UserDetails {
    private final long memberId; private final String email; private final String name;
    private final String role;            // "USER" | "ADMIN"
    private final String passwordHash;
    // getAuthorities() → "ROLE_" + role, getUsername() → email, getPassword() → passwordHash
    public long memberId() { ... } public String name() { ... } public boolean isAdmin() { ... }
}

@Configuration
public class SecurityConfig {
    @Bean SecurityContextRepository securityContextRepository() { return new HttpSessionSecurityContextRepository(); }
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }
    @Bean AuthenticationManager authenticationManager(AuthenticationConfiguration c) throws Exception { return c.getAuthenticationManager(); }

    @Bean SecurityFilterChain filterChain(HttpSecurity http, SecurityContextRepository repo, ObjectMapper om) throws Exception {
        http
          .securityContext(s -> s.securityContextRepository(repo))
          .csrf(c -> c.csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                      .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
          .authorizeHttpRequests(a -> a
              .requestMatchers(HttpMethod.GET, "/api/projects", "/api/projects/*",
                               "/api/projects/*/benefit-preview", "/api/projects/*/notices").permitAll()
              .requestMatchers("/api/auth/signup", "/api/auth/login", "/api/auth/me").permitAll()
              .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
              .requestMatchers("/api/admin/**").hasRole("ADMIN")
              .requestMatchers("/api/**").authenticated()
              .anyRequest().permitAll())                                   // SPA 정적 파일·화면 경로
          .exceptionHandling(e -> e
              .authenticationEntryPoint((req, res, ex) -> writeError(res, om, 401, "UNAUTHORIZED", "로그인이 필요합니다."))
              .accessDeniedHandler((req, res, ex) -> writeError(res, om, 403, "FORBIDDEN", "권한이 없습니다.")))
          .formLogin(AbstractHttpConfigurer::disable)
          .httpBasic(AbstractHttpConfigurer::disable)
          .logout(l -> l.logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)));
        return http.build();
    }
    // writeError: application/json 으로 ApiError 직렬화
}

/** Spring Security 6 SPA용 CSRF 처리: 쿠키 XSRF-TOKEN 발급, 헤더 X-XSRF-TOKEN 검증 */
final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {
    private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
    private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();
    @Override public void handle(HttpServletRequest req, HttpServletResponse res, Supplier<CsrfToken> token) {
        xor.handle(req, res, token);
        token.get();                       // 매 요청 쿠키를 발급해 SPA 가 항상 토큰을 갖게 함
    }
    @Override public String resolveCsrfTokenValue(HttpServletRequest req, CsrfToken token) {
        String header = req.getHeader(token.getHeaderName());
        return (StringUtils.hasText(header) ? plain : xor).resolveCsrfTokenValue(req, token);
    }
}
```
로그인 API(A)는 `AuthenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email, pw))` → `SecurityContextHolder`에 저장 → `request.getSession(true); request.changeSessionId();`(세션 고정 방지) → `securityContextRepository.saveContext(ctx, req, res)`.

### 6.5 공통 웹 — `common/web`

```java
/** 모든 페이지 응답 형식 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    public static <T> PageResponse<T> of(List<T> content, int page, int size, long total) {
        return new PageResponse<>(content, page, size, total, (int) Math.ceil(total / (double) size));
    }
}
/** 요청 키 헤더 이름과 형식 검증 */
public final class RequestKeys {
    public static final String HEADER = "Idempotency-Key";
    public static String require(String value) { /* 1~64자, [A-Za-z0-9-] 아니면 BusinessException(INVALID_INPUT) */ }
}
/** 배포 시 SPA 라우팅: 존재하지 않는 정적 경로는 index.html 로 (api/ 는 제외) */
@Configuration
public class SpaWebConfig implements WebMvcConfigurer {
    @Override public void addResourceHandlers(ResourceHandlerRegistry r) {
        r.addResourceHandler("/**").addResourceLocations("classpath:/static/").resourceChain(true)
         .addResolver(new PathResourceResolver() {
             @Override protected Resource getResource(String path, Resource location) throws IOException {
                 Resource res = location.createRelative(path);
                 if (res.exists() && res.isReadable()) return res;
                 return path.startsWith("api/") ? null : new ClassPathResource("/static/index.html");
             }
         });
    }
}
```

### 6.6 스케줄러·트랜잭션 설정 — `common/config`

```java
@Configuration @EnableScheduling
@ConditionalOnProperty(name = "app.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {}

@Configuration
public class TxConfig {
    @Bean @Primary
    TransactionTemplate transactionTemplate(PlatformTransactionManager tm) { return new TransactionTemplate(tm); }
    @Bean("requiresNewTx")   // 실패 기록 등 '별도 트랜잭션'용 (7.6)
    TransactionTemplate requiresNewTx(PlatformTransactionManager tm) {
        TransactionTemplate t = new TransactionTemplate(tm);
        t.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return t;
    }
}
```
스케줄 메서드는 각자 `@Scheduled(fixedDelayString = "${app.scheduler.delay-ms}")`로 작성하고, 실제 처리 로직은 테스트에서 직접 호출할 수 있게 별도 public 서비스 메서드로 분리한다.

## 7. 트랜잭션·동시성 공통 규약

### 7.1 격리 수준과 기본 원칙
- 격리 수준은 PostgreSQL 기본값 **READ COMMITTED**. SERIALIZABLE을 쓰지 않는 이유: 직렬화 실패 시 재시도 루프가 모든 트랜잭션에 필요해지고, 이 시스템의 충돌 지점(선착순 자리, 지갑, 마감)은 명시적 행 잠금 + 조건부 UPDATE로 정확히 막을 수 있기 때문이다.
- 돈·자리·상태가 바뀌는 처리는 **한 트랜잭션**에서 끝내고, 하나라도 실패하면 전부 롤백한다 (요구사항 5.3).
- 선착순 자리와 잔액은 **조건부 UPDATE**로 줄이고 영향 행 수가 0이면 실패 처리한다.
  - `UPDATE benefit SET remaining = remaining - 1 WHERE project_id = :p AND min_amount = :m AND remaining > 0`
  - `UPDATE wallet SET balance = balance - :amt WHERE wallet_id = :w AND balance >= :amt` (C의 LedgerService 내부)
- `@Transactional`은 서비스의 public 메서드에만 붙인다. **컨트롤러에는 붙이지 않는다.** 같은 클래스 안 호출(self-invocation)로는 트랜잭션이 새로 열리지 않으므로, 건별 트랜잭션·실패 기록은 `TransactionTemplate`/`requiresNewTx`나 별도 빈으로 처리한다.

### 7.2 전역 잠금 순서 (SIR-11 확장) — 모든 트랜잭션이 이 순서를 지킨다

```
request_key(INSERT 선점) → team → project → review | pledge → benefit(min_amount 오름차순)
  → refund | settlement → wallet(wallet_id 오름차순, LedgerService 내부에서만) → transfer INSERT
```
- 지갑 잠금은 **LedgerService만** 한다. 같은 종류의 행을 여러 개 잠글 때는 항상 키 오름차순(`ORDER BY ... FOR UPDATE`).

### 7.3 시각 기준
- 모든 시각 비교는 **DB 시각**으로 SQL 안에서 한다. 비교에는 `clock_timestamp()`(문장 실행 시점의 실제 시각)를 쓴다. `now()`는 트랜잭션 시작 시각이라 잠금 대기 뒤 재확인에는 부정확하다.
- 판정·완료 일시(`judged_at`, `completed_at`, `paid_at`, `canceled_at`, `decided_at`, `left_at`, `released_at`, `privacy_consent_at`)는 `clock_timestamp()`로 넣는다.
- Java는 `OffsetDateTime`(`rs.getObject("col", OffsetDateTime.class)`), JSON은 ISO-8601 오프셋 포함 문자열. 프론트는 `dayjs.tz(..., 'Asia/Seoul')`로 표시하고, `datetime-local` 입력값은 Asia/Seoul로 해석해 `+09:00`을 붙여 보낸다.

### 7.4 마감과 후원·취소의 순서 보장 (요구사항 5.3)
- **후원·취소(B)**: `SELECT status, end_at, benefit_policy FROM project WHERE project_id = :p FOR SHARE` 후 `status = 'ONGOING' AND clock_timestamp() < end_at` 확인. 아니면 `PROJECT_NOT_OPEN`.
- **마감(D)**: `SELECT ... FROM project WHERE project_id = :p AND status = 'ONGOING' AND end_at <= clock_timestamp() FOR UPDATE`. FOR UPDATE는 FOR SHARE와 충돌하므로 진행 중 후원·취소가 커밋될 때까지 기다린 뒤 집계한다. 마감이 잠금을 잡은 뒤 들어온 후원은 마감 커밋 후 바뀐 상태를 다시 읽어 거부된다.
- 그래서 "유효 후원액 = 마감 시점에 status = 'PAID'인 후원 금액 합계"가 정확하다.

### 7.5 멱등성(요청 키) 패턴 — 충전(C), 후원(B), 후원 취소(B)
1. **프론트**가 확인 화면을 열 때 `uuid.v4()`로 요청 키를 만들어 상태로 들고 있다가, 확정 버튼 요청의 `Idempotency-Key` 헤더로 보낸다. 네트워크 오류로 재시도할 때는 **같은 키**를 다시 보낸다. 성공하거나 `BENEFIT_CHANGED`로 재확인할 때는 **새 키**로 바꾼다. (`shared/api/idempotency.ts`의 `useIdempotencyKey()` 훅, 9.3절)
2. **백엔드** 구조: `XxxController` → `XxxFacade`(트랜잭션 없음) → `XxxTxService`(@Transactional).

```java
// Facade (트랜잭션 없음)
public PledgeOutcome pledge(PledgeCommand cmd) {
    try {
        return pledgeTxService.pledge(cmd);                       // @Transactional
    } catch (BusinessException e) {
        idempotency.recordFailure(cmd.requestKey(), cmd.memberId(), RequestAction.PLEDGE, e.code().name());
        throw e;
    }
}
// TxService (@Transactional)
public PledgeOutcome pledge(PledgeCommand cmd) {
    Optional<StoredResult> prev = idempotency.acquire(cmd.requestKey(), cmd.memberId(), RequestAction.PLEDGE);
    if (prev.isPresent()) return PledgeOutcome.replay(prev.get());   // 기존 결과 반환 (재실행하지 않음)
    ... 업무 처리 ...
    idempotency.succeed(cmd.requestKey(), "PLEDGE", pledgeId);
    return PledgeOutcome.success(...);
}
```
3. 같은 키가 동시에 두 번 오면 두 번째 INSERT는 첫 번째 트랜잭션이 끝날 때까지 기다린다. 첫 번째가 커밋되면 두 번째는 저장된 결과를, 롤백되면 두 번째가 선점해 정상 처리한다.
4. replay 응답: `SUCCEEDED`면 기존 결과를 다시 조회해 같은 형식으로 `replay: true`와 함께 200 응답, `FAILED`면 저장된 오류 코드로 같은 오류 응답.

### 7.6 실패 기록 패턴 — 환불·정산 재실행(D), 모집 시작(A)
```java
for (long id : targetIds) {
    try {
        txTemplate.executeWithoutResult(s -> worker.process(id));             // 건별 트랜잭션
        ok++;
    } catch (RuntimeException e) {
        requiresNewTx.executeWithoutResult(s -> recordFailure(id, e));        // 별도 트랜잭션
        failed++;
    }
}
```

### 7.7 잠금 대기와 오류 매핑
- `SET lock_timeout = '5s'` 초과(`55P03`)와 교착(`40P01`)은 `BUSY`(503). 잠금 순서를 지키면 교착은 생기지 않아야 하며, 생기면 버그로 보고 잠금 순서를 다시 확인한다.
- UNIQUE 위반은 `Constraints.violated(e, "제약이름")`으로 판별해 업무 오류로 바꾼다.

## 8. REST API 규약

### 8.1 공통 규칙
| 항목 | 규칙 |
|---|---|
| 경로 | 모두 `/api`로 시작. 공개 조회 `/api/projects`, 로그인 회원 본인 `/api/me/...`, 팀 관리 `/api/teams/...`·`/api/manage/projects/{id}/...`, 관리자 `/api/admin/...` |
| 메서드 | 조회 GET, 생성·동작 POST, 전체 수정 PUT. 물리 삭제 API는 없다(BR-15). 상태를 바꾸는 동작은 `POST .../동사` (예: `/review-request`, `/cancel`, `/retry`) |
| 본문 | JSON, 필드는 camelCase. 금액은 정수(원), 날짜·시각은 ISO-8601 문자열(`2026-12-02T16:04:00+09:00`, 날짜만이면 `2026-12-02`), 코드는 영문 대문자 문자열 |
| 성공 응답 | 생성 201(본문에 생성된 id 포함), 조회·동작 200, 본문 없음 204 |
| 오류 응답 | 항상 `ApiError` `{ code, message, details, fieldErrors }` (6.2절) |
| 목록 | 페이지 목록은 `?page=0&size=20` → `PageResponse`. 짧은 목록은 배열 |
| 인증 | 세션 쿠키. 상태 변경 요청은 `X-XSRF-TOKEN` 헤더 필수(axios가 자동 첨부) |
| 요청 키 | 충전·후원·후원 취소는 `Idempotency-Key` 헤더 필수 |
| 권한 | URL 보안(로그인·관리자) + 서비스의 `TeamAuthorization` 검사. 남의 데이터 요청은 403 또는 404 |
| 입력 검증 | 요청 DTO는 record + Bean Validation(`@NotBlank`, `@Size`, `@Min` 등). 검증 메시지는 한국어 |
| 문서 | 컨트롤러에 `@Tag`, `@Operation(summary = "...")`를 달아 Swagger에서 기능 ID가 보이게 한다 (예: `"[B-03] 후원 확정"`) |

### 8.2 전체 API 목록 (요청·응답 상세는 각 역할 Part 2)

| 담당 | 메서드 · 경로 | 기능 | 인증 |
|---|---|---|---|
| A | POST `/api/auth/signup` · POST `/api/auth/login` · POST `/api/auth/logout` · GET `/api/auth/me` | A-01, A-11 | 공개 / 로그인 |
| A | GET·POST `/api/teams` · GET `/api/teams/{teamId}` · POST `/api/teams/{teamId}/members` · POST `/api/teams/{teamId}/members/{memberId}/remove` · POST `/api/teams/{teamId}/leader` · POST `/api/teams/{teamId}/leave` | A-02, A-03, A-13 | 로그인 + 팀 권한 |
| A | GET·POST `/api/teams/{teamId}/projects` · GET·PUT `/api/manage/projects/{projectId}` · POST `.../review-request` · GET `.../reviews` · POST `.../notices` · POST `.../release` | A-04~A-06, A-10, A-12 | 로그인 + 팀 권한 |
| A | GET `/api/projects/{projectId}/notices` | A-12 공개 조회 | 공개 |
| A | GET `/api/admin/reviews` · GET `/api/admin/reviews/{projectId}` · POST `/api/admin/reviews/{projectId}/decision` | A-07, A-08 | 관리자 |
| B | GET `/api/projects` · GET `/api/projects/{projectId}` · GET `/api/projects/{projectId}/benefit-preview` | B-02, B-09 | 공개 |
| B | GET `/api/projects/{projectId}/pledge-preview` · POST `/api/projects/{projectId}/pledges` · GET `/api/pledges/{pledgeId}` | B-02~B-06 | 로그인 |
| B | GET `/api/me/pledges` · POST `/api/me/pledges/{pledgeId}/cancel` | B-07, B-08, D-10 | 로그인 |
| B | GET·PUT `/api/manage/projects/{projectId}/benefits` | B-01 | 로그인 + 팀 권한 |
| C | GET `/api/me/wallet` · POST `/api/me/wallet/charges` · GET `/api/me/wallet/transfers` | C-02~C-06 | 로그인 |
| C | GET `/api/admin/revenue` | C-07 | 관리자 |
| D | GET `/api/manage/projects/{projectId}/settlement` | D-01, D-05, D-06 표시 | 로그인 + 팀 권한 |
| D | GET `/api/manage/projects/{projectId}/rewards/groups` · GET `.../rewards` · POST `.../rewards` · POST `.../rewards/bulk` · POST `.../rewards/bulk-direct` · POST `.../rewards/{deliveryId}/resend` · PUT `.../rewards/{deliveryId}` · GET `.../rewards.csv` | D-07~D-09 | 로그인 + 팀 권한 |
| D | GET `/api/admin/operations` · GET `/api/admin/operations/projects/{projectId}` · POST `/api/admin/refunds/{refundId}/retry` · POST `/api/admin/operations/projects/{projectId}/refunds/retry` · POST `/api/admin/settlements/{settlementId}/retry` · GET `/api/admin/integrity` | D-01~D-06 | 관리자 |

## 9. 프론트엔드 공통 규약 (A가 Phase 0에 골격 생성)

### 9.1 화면(라우트) 지도

| 경로 | 화면 (UI ID) | 레이아웃 | 접근 | 담당 |
|---|---|---|---|---|
| `/` | `/projects`로 이동 | — | 공개 | B |
| `/signup`, `/login` | 회원가입·로그인 (UI-11) | Public | 비로그인 | A |
| `/projects` | 프로젝트 탐색 (UI-04 목록) | Public | 공개 | B |
| `/projects/:projectId` | 프로젝트 상세 (UI-04 상세) | Public | 공개 | B |
| `/projects/:projectId/pledge?amount=` | 후원 확인 (UI-05) | Public | 로그인 | B |
| `/pledges/:pledgeId/result` | 후원 완료 (UI-05) | Public | 로그인 | B |
| `/me/pledges` | 내 후원 (UI-06) | Public | 로그인 | B |
| `/me/wallet` | 지갑 충전·거래 내역 (UI-07) | Public | 로그인 | C |
| `/teams` | 내 팀 목록·팀 만들기 (UI-03) | Manage | 로그인 | A |
| `/teams/:teamId` | 팀원 관리 (UI-03) | Manage | 팀원 | A |
| `/teams/:teamId/projects`, `/teams/:teamId/projects/new` | 팀 프로젝트 목록·새 프로젝트 (UI-01) | Manage | 팀원 | A |
| `/manage/projects/:projectId` | 프로젝트 편집 (UI-01): 탭 기본 정보·혜택 그룹(B 컴포넌트)·심사·소식 | Manage | 팀원 | A (혜택 탭 B) |
| `/manage/projects/:projectId/rewards` | 혜택별 후원자·리워드 지급 (UI-08) | Manage | 팀원 | D |
| `/manage/projects/:projectId/settlement` | 펀딩 결과·정산·출시 (UI-09) | Manage | 팀원 | D |
| `/admin/reviews`, `/admin/reviews/:projectId` | 프로젝트 심사 (UI-02) | Admin | 관리자 | A |
| `/admin/operations`, `/admin/operations/projects/:projectId` | 마감·환불·정산 운영 (UI-10) | Admin | 관리자 | D |
| `/admin/integrity` | 정합성 검증 (UI-10) | Admin | 관리자 | D |
| `/admin/revenue` | 플랫폼 수입 (UI-10) | Admin | 관리자 | C |
| `*` | 404 화면 | Public | 공개 | A |

### 9.2 라우트 조립 방식 (충돌 방지)
- 각 feature가 `features/<name>/routes.tsx`에서 `export const <name>Routes: AppRoute[]`를 내보낸다. `AppRoute = RouteObject & { layout: 'public' | 'manage' | 'admin'; auth: 'public' | 'guest' | 'user' | 'admin' }`.
- A의 `app/router.tsx`가 모든 feature의 routes 배열을 import해서 레이아웃·가드로 감싸 `createBrowserRouter`를 만든다. **A는 Phase 0에 모든 feature 폴더와 빈 routes.tsx(“준비 중” 페이지 1개)를 만들어 두고**, 이후 각자는 자기 routes.tsx만 고친다.
- 페이지 컴포넌트는 `React.lazy`로 불러와 번들을 나눈다.

### 9.3 API 클라이언트 — `shared/api` (A)

```ts
// client.ts
export const api = axios.create({
  baseURL: '/api',
  withCredentials: true,
  xsrfCookieName: 'XSRF-TOKEN',
  xsrfHeaderName: 'X-XSRF-TOKEN',
  withXSRFToken: true,
});
api.interceptors.response.use(r => r, (err) => {
  const data = err.response?.data;
  return Promise.reject(new ApiErrorException(err.response?.status ?? 0, data?.code ?? 'NETWORK_ERROR',
                         data?.message ?? '서버에 연결할 수 없습니다.', data?.details ?? {}, data?.fieldErrors ?? {}));
});

// types.ts
export interface Page<T> { content: T[]; page: number; size: number; totalElements: number; totalPages: number; }
export class ApiErrorException extends Error {
  constructor(public status: number, public code: string, message: string,
              public details: Record<string, unknown>, public fieldErrors: Record<string, string>) { super(message); }
}

// idempotency.ts — 7.5절 규칙
export function useIdempotencyKey() {
  const [key, setKey] = useState(() => uuidv4());
  return { key, renew: () => setKey(uuidv4()) };
}
```
- 401을 받으면 전역 쿼리 오류 처리에서 `me` 캐시를 비우고 `/login?next=현재경로`로 보낸다(`app/queryClient.ts`).
- 각 feature의 `api.ts`는 **이 문서 Part 2의 요청·응답 타입을 TypeScript interface로 그대로** 선언하고, 호출 함수와 TanStack Query 훅(`useXxx`, `useXxxMutation`)을 export한다.
- Query 키 규칙: `['<feature>', ...]` (예: `['explore', 'list', {category, page}]`, `['wallet', 'me']`). 변경(mutation) 성공 시 영향받는 키를 `invalidateQueries` 한다 — 표 9.6.

### 9.4 인증 상태 — `shared/auth` (A)
- `useMe()`: `GET /api/auth/me` (401이면 `null`), `staleTime: 5분`. 앱 시작 시 한 번 호출되어 CSRF 쿠키도 받는다.
- `RequireAuth`(로그인 아니면 `/login?next=`), `RequireAdmin`(ADMIN 아니면 404 화면), `GuestOnly`(로그인 상태면 `/projects`).

### 9.5 디자인 시스템 — `index.css`·`shared/ui` (A)
응용프로그램 설계서 5장: 후원자 화면은 흰색·초록 톤과 썸네일, 탐색 헤더·필터에 반투명 효과, 금액·오류는 불투명 바탕. 개발팀·관리자는 같은 색·버튼에 **사이드바 + 요약 카드 + 표** 중심. 상태는 **색 + 텍스트**를 함께 표시. 기준 해상도 1440px 데스크톱(최소 1024px).

```css
@import "tailwindcss";
@theme {
  --color-brand-50:#f0fdf4; --color-brand-100:#dcfce7; --color-brand-500:#22c55e;
  --color-brand-600:#16a34a; --color-brand-700:#15803d;
  --color-ink:#111827; --color-muted:#6b7280; --color-line:#e5e7eb;
  --color-danger:#dc2626; --color-warn:#d97706; --color-info:#2563eb;
  --font-sans: "Pretendard", "Apple SD Gothic Neo", "Malgun Gothic", system-ui, sans-serif;
}
```

| 컴포넌트 | 용도·규칙 |
|---|---|
| `Button` | variant `primary`(초록)·`secondary`(흰 바탕 테두리)·`danger`·`ghost`, `loading` 시 스피너 + 비활성. **돈이 움직이는 버튼은 요청 중 반드시 비활성** |
| `Card`, `Table`, `Tabs`, `Pagination`, `Modal`, `ConfirmDialog` | 운영·관리 화면 공통 |
| `Field` + `Input`·`Textarea`·`Select` | 라벨, 도움말, `error` 메시지(빨강). react-hook-form `register` 그대로 받음 |
| `StatusBadge group code` | `format.ts` 라벨 + 아래 색 규칙 |
| `Money value sign?` | `12,000원`, `sign`이면 +초록/−빨강 |
| `DateTime value` / `Remaining end` | `2026.12.02 16:04` / `3일 4시간 남음`·`마감` |
| `ProgressBar percent` | 달성률(100% 초과 시 꽉 채우고 숫자는 그대로) |
| `EmptyState`, `Spinner`, `ErrorBox error` | 모든 조회 화면의 빈 상태·로딩·오류. `ErrorBox`는 `ApiErrorException.message` 표시 + 다시 시도 |
| `Toast` (`useToast()`) | 동작 성공·실패 알림 |

상태 배지 색: 진행·완료 계열(ONGOING, SUCCEEDED, RELEASED, PAID, DONE, SENT, DIRECT_DONE, APPROVED) 초록 / 대기 계열(DRAFT, IN_REVIEW, APPROVED 시작 대기, PENDING, RUNNING, 미지급) 회색·파랑 / 주의(REVISION, PARTIAL_FAIL) 주황 / 실패·종료(REJECTED, FAILED, CANCELED, REFUNDED) 빨강·회색.

`shared/lib/format.ts` 라벨 표 (누구도 따로 만들지 않는다):

| group | 코드 → 라벨 |
|---|---|
| `projectStatus` | DRAFT 작성 중, IN_REVIEW 심사 중, REJECTED 반려, APPROVED 시작 대기, ONGOING 모집 중, SUCCEEDED 펀딩 성공, FAILED 펀딩 실패, RELEASED 출시·공개 완료 |
| `category` | DIGITAL 디지털 제품, PERFORMANCE 공연, PUBLICATION 출판, EVENT 기타 행사 |
| `policy` | CUMULATIVE 누적형, SINGLE 택1형 |
| `pledgeStatus` | PAID 후원 완료, CANCELED 취소, REFUNDED 환불 |
| `transferType` | CHARGE 충전, PLEDGE 후원, REG_FEE 등록비, REFUND 반환, FEE 성공 수수료, PAYOUT 정산 지급 |
| `refundStatus` | PENDING 처리 대기, DONE 완료, FAILED 실패 |
| `refundReason` | CANCEL 후원 취소, FUNDING_FAILED 목표 미달, REVIEW_REJECTED 심사 반려 |
| `settlementStatus` | PENDING 지급 대기, PAID 지급 완료, FAILED 지급 실패 |
| `deliveryStatus` | (null) 미지급, SENT 발송, DIRECT_DONE 외부 지급 완료, FAILED 발송 실패 |
| `decision` | APPROVED 승인, REVISION 보완 요청, REJECTED 반려 |
| `jobType` / `jobStatus` | CLOSE 마감, REFUND 환불, SETTLE 정산 / RUNNING 실행 중, DONE 완료, PARTIAL_FAIL 일부 실패 |
| `teamRole` | LEADER 대표, MEMBER 팀원 |

함수: `won(n)`, `dt(iso)`, `date(iso)`, `remaining(endIso)`, `percent(part, whole)`, `label(group, code)`.

### 9.6 레이아웃과 feature 간 교차 사용

| 레이아웃 (A) | 구성 |
|---|---|
| `PublicLayout` | 상단 고정 헤더(반투명 흰 배경 `backdrop-blur`): 로고 "DANKOOK LAUNCH" → `/projects` · 프로젝트 탐색 · 내 후원 · 지갑 · 내 팀 · (관리자) 관리자 · **잔액 칩(C의 `WalletBalanceChip`)** · 이름/로그아웃 또는 로그인·회원가입. 본문 최대 폭 1200px |
| `ManageLayout` | 같은 헤더 + 왼쪽 사이드바: 내 팀 목록, 선택된 팀의 프로젝트 목록, 선택된 프로젝트의 하위 메뉴(기본 정보 `/manage/projects/:id` · 리워드 지급 `/rewards` · 정산·출시 `/settlement`) |
| `AdminLayout` | 같은 헤더 + 왼쪽 사이드바: 심사 · 마감·환불·정산 운영 · 정합성 검증 · 플랫폼 수입 |

| 내보내는 쪽 | export (feature `index.ts`) | 쓰는 쪽 |
|---|---|---|
| A `project-manage` | `useProjectManage(projectId)`, `releaseProject()` / `useReleaseMutation`, `ProjectManageHeader`(프로젝트명·상태 배지·팀명) | D(정산·리워드 화면 상단, 출시 폼) |
| B `benefit` | `<BenefitEditor projectId={...} />` | A(프로젝트 편집 화면 "혜택 그룹" 탭) |
| C `wallet` | `<WalletBalanceChip />`, `useWallet()`, `walletKeys` | A(헤더), B(후원 확인 화면 잔액) |

mutation 성공 후 무효화할 Query 키:

| 동작 | invalidate |
|---|---|
| 후원 확정·취소 (B) | `['wallet']`, `['explore']`, `['myPledges']`, `['pledge','preview', projectId]` |
| 충전 (C) | `['wallet']` |
| 심사 요청 (A) | `['wallet']`, `['projectManage', projectId]` |
| 출시 등록 (A, D 화면에서 호출) | `['projectManage', projectId]`, `['settlement', projectId]` |
| 리워드 동작 (D) | `['rewards', projectId]` |

### 9.7 화면 공통 동작 규칙
- 모든 조회 화면: 로딩 `Spinner`, 빈 결과 `EmptyState`, 오류 `ErrorBox`.
- 폼: 클라이언트 검증(zod)은 서버 규칙과 같게 하되, **최종 판정은 서버**. 서버 `fieldErrors`는 `setError`로 해당 입력란에 표시, 그 외 오류는 폼 상단 `ErrorBox` 또는 `Toast`.
- 돈·상태가 바뀌는 동작(후원, 취소, 충전, 심사 요청, 심사 결정, 재실행, 출시)은 `ConfirmDialog`로 한 번 더 확인한다(충전·후원은 확인 화면 자체가 확인 단계).
- 버튼·메뉴 노출은 응답의 권한 필드(`myRole`, `isLeader`, `editableFields` 등)로 결정하되, **서버가 항상 다시 검사**한다(TS-11).

## 10. 정합성 검증 SQL (SIR-10) — 결과가 0행이면 정상

D가 운영 화면(`/admin/integrity`)에 그대로 쓰고, 모든 역할은 자기 통합 테스트 마지막에 해당 SQL이 0행인지 확인한다.

```sql
-- [IC-1] 지갑 잔액 = 원장 입금 합계 - 출금 합계 (BR-16) : 결과 0행이면 정상
SELECT w.wallet_id, w.owner_type, w.balance,
       COALESCE(i.total, 0) - COALESCE(o.total, 0) AS ledger_net
FROM wallet w
LEFT JOIN (SELECT to_wallet_id AS wid, SUM(amount) AS total FROM transfer GROUP BY to_wallet_id) i ON i.wid = w.wallet_id
LEFT JOIN (SELECT from_wallet_id AS wid, SUM(amount) AS total FROM transfer
           WHERE from_wallet_id IS NOT NULL GROUP BY from_wallet_id) o ON o.wid = w.wallet_id
WHERE w.balance <> COALESCE(i.total, 0) - COALESCE(o.total, 0);

-- [IC-2] 선착순 정원 = 남은 자리 + 부여(GRANTED) 자리 (BR-08) : 0행이면 정상
SELECT b.project_id, b.min_amount, b.capacity, b.remaining,
       COUNT(pb.pledge_id) FILTER (WHERE pb.status = 'GRANTED') AS granted
FROM benefit b
LEFT JOIN pledge_benefit pb ON pb.project_id = b.project_id AND pb.min_amount = b.min_amount
WHERE b.capacity IS NOT NULL
GROUP BY b.project_id, b.min_amount, b.capacity, b.remaining
HAVING b.capacity <> b.remaining + COUNT(pb.pledge_id) FILTER (WHERE pb.status = 'GRANTED');

-- [IC-3] 프로젝트 보관 지갑 잔액 = 유효 후원액 - (지급 완료된 정산 총액) (BR-17) : 0행이면 정상
SELECT p.project_id, p.status, w.balance,
       COALESCE(pl.paid_sum, 0) - COALESCE(CASE WHEN s.status = 'PAID' THEN s.gross_amount END, 0) AS expected
FROM project p
JOIN wallet w ON w.project_id = p.project_id
LEFT JOIN (SELECT project_id, SUM(amount) AS paid_sum FROM pledge WHERE status = 'PAID' GROUP BY project_id) pl
       ON pl.project_id = p.project_id
LEFT JOIN settlement s ON s.project_id = p.project_id
WHERE w.balance <> COALESCE(pl.paid_sum, 0) - COALESCE(CASE WHEN s.status = 'PAID' THEN s.gross_amount END, 0);

-- [IC-4] 정산 산식·포함 결제·원장 (BR-12) : 0행이면 정상
SELECT s.settlement_id, s.project_id, s.gross_amount, s.fee_amount, s.net_amount,
       p.confirmed_amount, it.item_sum, tf.fee_tf, tf.payout_tf
FROM settlement s
JOIN project p ON p.project_id = s.project_id
LEFT JOIN (SELECT settlement_id, SUM(included_amount) AS item_sum FROM settlement_item GROUP BY settlement_id) it
       ON it.settlement_id = s.settlement_id
LEFT JOIN (SELECT settlement_id,
                  SUM(amount) FILTER (WHERE type = 'FEE')    AS fee_tf,
                  SUM(amount) FILTER (WHERE type = 'PAYOUT') AS payout_tf
           FROM transfer WHERE settlement_id IS NOT NULL GROUP BY settlement_id) tf
       ON tf.settlement_id = s.settlement_id
WHERE s.fee_amount <> FLOOR(s.gross_amount * s.fee_rate)
   OR s.fee_amount + s.net_amount <> s.gross_amount
   OR s.gross_amount <> p.confirmed_amount
   OR s.gross_amount <> COALESCE(it.item_sum, 0)
   OR (s.status = 'PAID' AND (COALESCE(tf.fee_tf, 0) <> s.fee_amount OR COALESCE(tf.payout_tf, 0) <> s.net_amount))
   OR (s.status <> 'PAID' AND (tf.fee_tf IS NOT NULL OR tf.payout_tf IS NOT NULL));
```

## 11. 테스트 규약

### 11.1 백엔드
- 통합 테스트는 `support/IntegrationTestSupport`(C가 Phase 1에 제공)를 상속한다. PostgreSQL 16 Testcontainers 1개를 JVM 전체에서 공유, `test` 프로필(스케줄러 꺼짐).
- 테스트끼리 데이터를 지우지 않는다(원장·발송 이력은 트리거로 삭제 불가). **테스트마다 새 회원·팀·프로젝트를 만든다.** 이메일은 `Fixtures.uniqueEmail()`.
- 픽스처(A가 Phase 1에 제공, `support/Fixtures`): `long member()`, `long memberWithBalance(long amount)`(C의 충전 서비스 사용), `long admin()`, `long team(long leaderId)`, `long ongoingProject(long teamId, long goal, String policy, OffsetDateTime endAt, List<BenefitSpec> benefits)`(테스트 전용 직접 SQL + `createProjectWallet`), `record BenefitSpec(long minAmount, String name, Integer capacity)`, `LoginMember login(long memberId)`(MockMvc `with(user(...))`용).
- **API 테스트**: 각 컨트롤러마다 MockMvc로 성공 1개 + 대표 오류(400/401/403/409) 각 1개 이상. 상태 변경 요청은 `.with(csrf())`.
- 동시성 테스트 도구(C 제공, `support/Concurrency`):

```java
public static <T> List<Result<T>> run(int threads, IntFunction<Callable<T>> taskOf) throws InterruptedException {
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    CountDownLatch ready = new CountDownLatch(threads), start = new CountDownLatch(1);
    List<Future<T>> futures = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
        Callable<T> task = taskOf.apply(i);
        futures.add(pool.submit(() -> { ready.countDown(); start.await(); return task.call(); }));
    }
    ready.await(); start.countDown();
    List<Result<T>> results = new ArrayList<>();
    for (Future<T> f : futures) {
        try { results.add(Result.ok(f.get(30, TimeUnit.SECONDS))); }
        catch (ExecutionException e) { results.add(Result.fail(e.getCause())); }
        catch (TimeoutException e) { results.add(Result.fail(e)); }
    }
    pool.shutdownNow();
    return results;
}
public record Result<T>(T value, Throwable error) { static <T> Result<T> ok(T v) {...} static <T> Result<T> fail(Throwable t) {...} boolean ok() {...} }
```
- 검증 시나리오 테스트 이름은 `TS03_마지막_한자리_동시후원_1건만_성공()`처럼 TS 번호로 시작한다.

### 11.2 프론트엔드
- `npm run build`(타입 검사 포함)와 `npm run lint`가 CI에서 통과해야 한다.
- E2E(C 담당, `frontend/e2e`): 13장 시연 시나리오를 Playwright로 자동 실행. 각 역할은 자기 화면의 주요 요소에 `data-testid`를 붙인다(예: `pledge-confirm-button`, `wallet-balance`, `review-request-button`). 테스트 ID 이름은 각 역할 Part 2에 적힌 것을 쓴다.

## 12. 배포 (C 담당, 2.1의 단일 서버 방식)

```dockerfile
# Dockerfile (저장소 루트)
FROM node:22-alpine AS fe
WORKDIR /fe
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ .
RUN npm run build

FROM gradle:8-jdk21 AS be
WORKDIR /be
COPY backend/ .
COPY --from=fe /fe/dist ../frontend/dist
RUN gradle bootJar --no-daemon -x test

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=be /be/build/libs/*.jar app.jar
ENV TZ=Asia/Seoul
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```
`docker-compose.prod.yml`: `db`(postgres:16, 볼륨) + `app`(위 이미지, `DB_HOST=db`, 8080:8080). 실행: `docker compose -f docker-compose.prod.yml up -d --build` → `http://서버:8080` 하나로 프론트·API 모두 동작. 선택: AWS EC2(t3.small)에 Docker 설치 후 같은 명령으로 시연 서버 구성.

## 13. 완성 기준 — 통합 시연 시나리오 (이 순서가 브라우저에서 끝까지 되면 "완성")

시연 데이터 로더(D, `demo` 프로필)로 계정과 프로젝트를 준비한 뒤 진행한다. 3주차 통합 점검과 C의 Playwright E2E가 이 표를 그대로 따른다.

| # | 단계 | 화면 | 확인 | 담당 |
|---|---|---|---|---|
| 1 | 신규 회원 가입(동의 2개) → 로그인 | `/signup`, `/login` | 헤더에 이름·잔액 0원 | A, C |
| 2 | 지갑 30,000원 충전, 같은 요청 재전송 | `/me/wallet` | 잔액 30,000, 거래 내역 1건 (중복 없음) | C |
| 3 | 팀 만들기 → 팀원 이메일 추가 → 대표 위임 후 되돌리기 | `/teams/:id` | 대표 1명 유지 | A |
| 4 | 새 프로젝트 작성 → 혜택 그룹 3개(3,000/10,000/20,000 정원 10) + 누적형 | `/manage/projects/:id` | 저장, DRAFT | A, B |
| 5 | 심사 요청 | 같은 화면 | 잔액 −10,000(등록비), 심사 중 | A, C |
| 6 | 관리자: 보완 요청 → 팀: 수정·재요청(등록비 없음) → 관리자: 승인 | `/admin/reviews/:id` | 심사 이력 2차, 시작 대기 | A |
| 7 | 시작 시각 도래 → 자동 모집 시작 | 상세 | 모집 중, 후원 버튼 | A |
| 8 | 다른 회원: 탐색 → 상세 → 25,000원 후원 | `/projects`, `/projects/:id/pledge` | 혜택 1·2·3, 남은 자리 9/10, 잔액 차감 | B, C |
| 9 | 후원 취소 | `/me/pledges` | 전액 반환, 자리 10/10 | B, D |
| 10 | 마지막 1자리 경쟁 (정원 1 프로젝트, 두 브라우저 동시) | 후원 확인 | 1명 성공, 1명 "혜택이 바뀌었습니다" | B |
| 11 | 목표 달성 프로젝트 마감 → 자동 판정·정산 | `/manage/projects/:id/settlement` | 수수료 10,800 / 지급 169,200, 대표 지갑 증가 | D |
| 12 | 대표: 출시·공개 등록 | 같은 화면 | 출시·공개 완료 | A, D |
| 13 | 팀: 리워드 코드 일괄 입력(두 번) → 발송 실패 건 재발송 → CSV | `/manage/projects/:id/rewards` | 중복 배정 없음, 재발송 성공 | D |
| 14 | 후원자: 내 후원에서 코드 확인 | `/me/pledges` | 코드·지급 상태 표시 | B |
| 15 | 목표 미달 프로젝트 마감 → 1건 환불 실패 → 관리자 재실행 | `/admin/operations/projects/:id` | 실패 1 → 완료, 중복 지급 없음 | D |
| 16 | 관리자: 플랫폼 수입·정합성 검증 | `/admin/revenue`, `/admin/integrity` | 순수입 = 플랫폼 잔액, IC-1~4 모두 정상 | C, D |
| 17 | 권한 없는 팀원이 심사 요청 API 직접 호출 | Swagger 또는 curl | 403, 데이터 불변 | A |

## 14. 물리적 설계서 구성과 담당

과목 교재(Connolly & Begg)의 물리적 데이터베이스 설계 단계(3~8단계)를 장 구성으로 쓴다. 각자 `docs/physical-design/` 아래 자기 파일에 Markdown으로 쓰고, 마지막에 **A가 하나의 문서(표지·목차 포함, 기존 설계서와 같은 양식: 과목 데이터베이스설계 / 지도교수 나연묵 / 작성자 강동규, 문형주, 박세웅, 정유찬)로 편집**한다. 응용프로그램 설계서 1.1절(구현 환경)도 2.1의 선정 표로 갱신한다(A).

| 장 | 내용 | 담당 | 파일 |
|---|---|---|---|
| 1 | 문서 개요, 목적·범위, 대상 DBMS(PostgreSQL 16)·서버 환경, 인코딩(UTF8)·시간대(Asia/Seoul), 시스템 구성도(2.2) | A | `01-overview.md` |
| 2 | 물리 설계 표준: 타입 매핑 확정표, 명명 규칙(pk_/fk_/uq_/ck_/ux_/ix_/tg_), IDENTITY, 삭제 정책 | A | `02-standards.md` |
| 3.1 | 기본 릴레이션 설계: 테이블별 DDL, 컬럼 정의표, 저장 매개변수 | 각자 자기 테이블 | `03-1-base-{a,b,c,d}.md` |
| 3.2 | 유도 데이터 표현 (remaining·balance·confirmed_amount·fee/net·job 건수) | B(remaining), C(balance), D(나머지) | `03-2-derived-{b,c,d}.md` |
| 3.3 | 일반 제약조건 설계: BR/SIR → CHECK·UNIQUE·트리거·애플리케이션 대응표 | 각자 | `03-3-constraints-{a,b,c,d}.md` |
| 4.1 | 트랜잭션 분석: 트랜잭션/릴레이션 교차표(I·R·U·D), 빈도·피크 가정, 주요 질의의 WHERE·JOIN·ORDER BY 컬럼 | 각자 → **C가 통합 교차표** | `04-1-transactions-{a,b,c,d}.md` |
| 4.2 | 파일 구성 선택: 힙 + fillfactor, 클러스터·해시·파티셔닝을 쓰지 않은 이유 | C | `04-2-file-organization.md` |
| 4.3 | 인덱스 선택: 인덱스별 대상 질의·선택 이유·EXPLAIN (ANALYZE) 결과 | 각자 | `04-3-indexes-{a,b,c,d}.md` |
| 4.4 | 디스크 공간 추정: 계산 + 실측(`pg_total_relation_size`) 비교 | 각자 → **D가 합계** | `04-4-disk-{a,b,c,d}.md` |
| 4.5 | 동시성 제어 설계: 격리 수준, 전역 잠금 순서, 트랜잭션별 잠금 순서, 멱등성 | C(공통) + 각자 | `04-5-concurrency-{a,b,c,d}.md` |
| 5 | 사용자 뷰 설계: 사용자 뷰(후원자·개발팀·관리자)별 SQL VIEW 또는 질의와 그것을 쓰는 API | 각자 | `05-views-{a,b,c,d}.md` |
| 6 | 보안 메커니즘: 애플리케이션 보안(해시, 세션·CSRF, 서버 권한 검사, 개인정보 동의) / DB 보안(역할·권한, 원장 불변 트리거) | A(앱) + C(DB) | `06-security-{a,c}.md` |
| 7 | 통제된 중복(비정규화) 검토 | B, C, D | `07-redundancy-{b,c,d}.md` |
| 8 | 운영·모니터링: 백업·복구, 정합성 검증, 성능 지표, 동시성 검증 결과(TS) 종합 | D (각자 TS 결과 제공) | `08-operations.md` |

### 14.1 공통 가정 (모두 같은 숫자를 쓴다)

| 테이블 | 초기 행 수 | 연간 증가 | 근거 |
|---|---|---|---|
| member | 5,000 | 1,500 | 재학생 일부 가입 가정 |
| team / team_member | 300 / 1,200 | 100 / 400 | 팀당 평균 4명 |
| project | 200 | 200 | 학기당 100개 |
| review | 260 | 260 | 프로젝트당 평균 1.3차 |
| notice | 600 | 600 | 프로젝트당 3건 |
| benefit | 800 | 800 | 프로젝트당 4그룹 |
| pledge | 16,000 | 16,000 | 프로젝트당 평균 80건 |
| pledge_benefit | 28,000 | 28,000 | 후원당 1.75그룹 |
| wallet | 5,201 | 1,700 | 회원 + 진행 프로젝트 + 플랫폼 1 |
| payment | 26,200 | 26,200 | 후원 16,000 + 충전 10,000 + 등록비 200 |
| transfer | 30,000 | 30,000 | 결제 + 환불 3,500 + 정산 2건×130 |
| request_key | 28,000 | 28,000 | 충전·후원·취소 요청 |
| job | 500 | 500 | |
| refund | 3,500 | 3,500 | 취소 1,500 + 목표 미달 2,000 + 반려 20 |
| settlement / settlement_item | 130 / 10,400 | 130 / 10,400 | 성공률 65% |
| delivery / email_log | 20,000 / 21,000 | 20,000 / 21,000 | 재발송 5% |

피크 부하 가정: 인기 프로젝트 마감 직전 후원 확정 분당 30건, 프로젝트 상세 조회 분당 300건, 목록 조회 분당 200건, 충전 분당 20건, 마감 배치 1분 주기.

### 14.2 디스크 공간 추정 방법 (PostgreSQL 8KB 페이지)
- 행 크기 ≈ 튜플 헤더 24B + 컬럼 데이터(BIGINT·TIMESTAMPTZ 8B, INTEGER 4B, DATE 4B, NUMERIC(5,4) 약 8B, VARCHAR/TEXT = 평균 길이 + 1B) → 8B 정렬
- 페이지당 행 수 = FLOOR((8,192 − 24) × fillfactor / (행 크기 + 4B 라인 포인터)), 테이블 크기 = CEIL(행 수 / 페이지당 행 수) × 8KB
- B-tree 인덱스 항목 ≈ 8B + 키 크기(8B 정렬) + 4B, 리프 채움 90%
- 계산값 옆에 시연 데이터 적재 후 `SELECT pg_size_pretty(pg_total_relation_size('테이블명'))` 실측값을 함께 적는다.

### 14.3 트랜잭션/릴레이션 교차표 양식 (4.1)

| 트랜잭션 | member | team | team_member | project | review | notice | benefit | pledge | pledge_benefit | wallet | payment | transfer | request_key | job | refund | settlement | settlement_item | delivery | email_log |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| (예) T-B03 후원 확정 | R |  |  | R(S) |  |  | R(X) U | I | I | U | I | I | I |  |  |  |  |  |  |

R=읽기, I=삽입, U=수정, D=삭제, (S)=FOR SHARE, (X)=FOR UPDATE.

## 15. 일정 (Phase)

| Phase | 기간(예시) | A | B | C | D |
|---|---|---|---|---|---|
| 0 | 1~2일차 | **모노레포 골격: 백엔드(V1 DDL·common·보안) + 프론트(라우터·레이아웃·공용 UI·API 클라이언트·빈 feature) PR** | 프롬프트 숙지, API 타입 초안, 화면 와이어 | 포트 구현 초안 | RefundService 초안 |
| 1 | 3~6일차 | 인증 API·화면, 팀 API·화면, TeamAuthorization, Fixtures | 혜택 편집기, 탐색·상세 API·화면, BenefitCalculator | **포트 4종 + 테스트 기반(4일차까지 머지)**, 충전 API·지갑 화면·잔액 칩 | **RefundService(5일차까지 머지)**, 마감 판정 |
| 2 | 2주차 | 프로젝트 편집·심사 요청·관리자 심사·모집 시작·소식 (API + 화면) | 후원 확인·확정·결과, 취소, 내 후원 (API + 화면) | 거래 내역, 플랫폼 수입, CI·Dockerfile | 환불 배치·정산, 운영 화면 |
| 3 | 3주차 전반 | TS-11·12, 통합 버그 수정 | TS-01~06 | E2E(13장), 배포 리허설 | 리워드·정산·정합성 화면, 시연 데이터, TS-07~10 |
| 4 | 3주차 후반 | 물리적 설계서·응용프로그램 설계서 갱신 편집 | 담당 섹션 + EXPLAIN | 교차표·4.2·6장 | 디스크 합계·8장 |

마감일이 정해지면 Phase 비율만 유지해 날짜를 바꾼다. **A의 Phase 0 골격, C의 포트, D의 RefundService**가 늦으면 나머지가 막히므로 이 셋을 최우선으로 한다.

---

# Part 2. 역할 D 상세 — 마감·환불·정산·리워드 지급

## D.1 담당 범위

| 구분 | 내용 |
|---|---|
| 소유 테이블 | job, refund, settlement, settlement_item, delivery, email_log, reward_batch (+ Part 1 3.1 예외: 마감 시 project 판정 컬럼, 환불 완료 시 pledge.status) |
| 기능 | D-01 마감 판정, D-02 실패 프로젝트 환불 등록, D-03 건별 환불 실행, D-04 환불 재실행, D-05 정산·정산 상세 생성, D-06 정산 지급(FEE·PAYOUT), D-07 혜택별 후원자 조회, D-08 리워드 지급(이메일 모의 발송·외부 지급), D-09 일괄 입력·CSV·미지급 필터·재발송, D-10 후원자 리워드 조회(데이터 제공, 화면은 B의 내 후원) |
| 프론트 화면 | `/manage/projects/:projectId/rewards` 리워드 지급(UI-08), `/manage/projects/:projectId/settlement` 펀딩 결과·정산·출시(UI-09, 출시는 A의 API 호출), `/admin/operations`·`/admin/operations/projects/:projectId` 운영(UI-10), `/admin/integrity` 정합성 |
| 공통 제공물 | `RefundService`(최우선), 마감·환불·정산 스케줄러, `FaultInjector`, `MockMailSender`, **시연 데이터 로더**(13장 시연·E2E의 전제), 백업 스크립트 |
| 검증 시나리오 | TS-04(마감 쪽), TS-07, TS-08, TS-09, TS-10 / 13장 시연 11·12·13·15·16단계 |
| 내가 호출하는 것 | 백엔드: `WalletService`·`LedgerService`(C), `TeamAuthorization`(A), A·B·C 서비스(시연 데이터 로더에서만) / 프론트: A의 `useProjectManage`·`useReleaseMutation`·`ProjectManageHeader` |
| 물리적 설계서 | 4.4 디스크 합계, 8장 운영·모니터링 |

## D.2 백엔드 Phase 1 — `RefundService` 구현 (5일차까지 머지, A·B가 사용)

PR에서 A가 만든 `common/port/temp/`의 RefundService 임시 구현을 삭제한다.

```java
@Service
public class RefundServiceImpl implements RefundService {
    @Transactional(propagation = Propagation.MANDATORY)
    public long refundImmediately(long paymentId, RefundReason reason) {
        PaymentRow pay = loadPayment(paymentId);   // SQL ①
        // 사유-결제유형 검증: CANCEL → PLEDGE, REVIEW_REJECTED → REG_FEE, FUNDING_FAILED → PLEDGE
        long refundId = insertPending(pay, reason); // SQL ②, uq_refund_payment 위반 → ALREADY_REFUNDED
        executeLocked(refundId, pay);               // SQL ③~④ (D.3.3 실행 절차와 같은 메서드)
        return refundId;
    }
}
```
```sql
-- ① 원결제
SELECT pay.payment_id, pay.member_id, pay.type, pay.amount, pay.project_id, pay.pledge_id,
       COALESCE(pl.project_id, pay.project_id) AS project_id_resolved
  FROM payment pay LEFT JOIN pledge pl ON pl.pledge_id = pay.pledge_id WHERE pay.payment_id = :paymentId;
-- ② 환불 등록 (금액 = 원결제 금액, BR-11)
INSERT INTO refund (payment_id, amount, reason, status) VALUES (:paymentId, :amount, :reason, 'PENDING') RETURNING refund_id;
-- ③ PLEDGE : from = walletService.projectWalletId(project_id_resolved) / REG_FEE : from = walletService.platformWalletId()
--    to = walletService.memberWalletId(pay.member_id)      ← 원납부자
--    faultInjector.beforeRefund(refundId, paymentId)
--    ledger.move(REFUND, from, to, amount, TransferCause.refund(refundId))
-- ④ 완료
UPDATE refund SET status = 'DONE', attempt_count = attempt_count + 1, last_error = NULL, completed_at = clock_timestamp()
 WHERE refund_id = :refundId;
```
pledge 상태는 호출자가 바꾼다(취소는 B가 CANCELED, 목표 미달 배치는 D가 REFUNDED).

`SettleErrorCode`: `ALREADY_REFUNDED`(409), `REWARD_NOT_ALLOWED`(409), `ALREADY_DELIVERED`(409), `NOT_EMAIL_DELIVERY`(409), `NOT_RETRYABLE`(409).

`FaultInjector`(settle 패키지): `beforeRefund(long refundId, long paymentId)`, `beforePayout(long settlementId)`. 기본 `NoFaultInjector`. 테스트는 `@TestConfiguration @Primary`로 특정 id에서 예외. 시연용 `DemoFaultInjector`(`@Profile("demo")`): 원결제 회원 이메일에 `+rf`가 있고 `attempt_count = 0`이면 1회 실패.

## D.3 백엔드 — 마감 판정, 환불 배치, 정산

### D.3.1 스케줄러 `ClosingScheduler`
```java
@Scheduled(fixedDelayString = "${app.scheduler.delay-ms}")
public void tick() {
    closingService.closeDueProjects();        // D-01 (+ 성공: 정산 생성 D-05 / 실패: 환불 등록 D-02)
    refundBatchService.runPending();          // D-03: PENDING 만 자동 (FAILED 는 관리자 재실행 D-04)
    settlementService.payPending();           // D-06: PENDING 만 자동 (FAILED 는 관리자 재실행)
}
```
public 메서드는 테스트·관리자 API에서 직접 호출. 요구사항 5.2 "종료 후 1분 이내 판정" 충족.

### D.3.2 마감 판정 (D-01, D-02, D-05, SIR-04) — 프로젝트별 1 트랜잭션
```sql
SELECT project_id FROM project WHERE status = 'ONGOING' AND end_at <= clock_timestamp() ORDER BY end_at LIMIT 50;   -- 후보 (ix_project_ongoing_end)
-- ===== 프로젝트별 트랜잭션 =====
-- 1. 배타 잠금: 진행 중 후원·취소(FOR SHARE)가 끝날 때까지 대기 (Part 1 7.4)
SELECT project_id, goal_amount, fee_rate FROM project
 WHERE project_id = :p AND status = 'ONGOING' AND end_at <= clock_timestamp() FOR UPDATE;   -- 0행: 이미 처리됨 → 종료
-- 2. 유효 후원액
SELECT COALESCE(SUM(amount), 0) FROM pledge WHERE project_id = :p AND status = 'PAID';
-- 3. BR-17: walletService.balanceOf(projectWalletId(p)) == 유효 후원액, 아니면 예외 → 롤백 + 실패 job
-- 4. 판정
UPDATE project SET status = CASE WHEN :sum >= goal_amount THEN 'SUCCEEDED' ELSE 'FAILED' END,
                   confirmed_amount = :sum, judged_at = clock_timestamp() WHERE project_id = :p;
-- 5a. 성공 → 정산 + 정산 상세 (D-05, BR-12)
INSERT INTO settlement (project_id, gross_amount, fee_rate, fee_amount, net_amount, status)
VALUES (:p, :sum, :feeRate, FLOOR(:sum * :feeRate), :sum - FLOOR(:sum * :feeRate), 'PENDING') RETURNING settlement_id;
INSERT INTO settlement_item (settlement_id, payment_id, included_amount)
SELECT :sid, pay.payment_id, pay.amount FROM pledge pl JOIN payment pay ON pay.pledge_id = pl.pledge_id
 WHERE pl.project_id = :p AND pl.status = 'PAID';
-- 5b. 실패 → PAID 후원마다 환불 등록 (D-02, 재실행 안전)
INSERT INTO refund (payment_id, amount, reason, status)
SELECT pay.payment_id, pay.amount, 'FUNDING_FAILED', 'PENDING' FROM pledge pl JOIN payment pay ON pay.pledge_id = pl.pledge_id
 WHERE pl.project_id = :p AND pl.status = 'PAID'
ON CONFLICT (payment_id) DO NOTHING;
-- 6. INSERT INTO job (project_id, job_type, status, target_count, completed_count, ended_at) VALUES (:p, 'CLOSE', 'DONE', 1, 1, clock_timestamp());
```
- 예외 시 롤백 후 `requiresNewTx`로 `INSERT INTO job (project_id, job_type, status, target_count, failed_count, ended_at) VALUES (:p, 'CLOSE', 'PARTIAL_FAIL', 1, 1, clock_timestamp())` + 로그. 다음 주기 재시도.
- Java에서도 `BigDecimal.valueOf(sum).multiply(feeRate).setScale(0, RoundingMode.FLOOR)`로 같은 값을 확인. 180,000원 → 수수료 10,800원, 지급액 169,200원.
- 등록비는 반환하지 않는다(BR-10). 후원 0건 → FAILED, 환불 0건.

### D.3.3 환불 실행 (D-03, D-04, SIR-05) — 환불 1건당 1 트랜잭션
`RefundBatchService.runPending()` → PENDING 환불이 있는 프로젝트별 `run(projectId, includeFailed=false)`. 관리자 재실행은 `includeFailed=true`.
```sql
SELECT r.refund_id FROM refund r JOIN payment pay ON pay.payment_id = r.payment_id JOIN pledge pl ON pl.pledge_id = pay.pledge_id
 WHERE pl.project_id = :p AND r.reason = 'FUNDING_FAILED'
   AND r.status IN ('PENDING', CASE WHEN :includeFailed THEN 'FAILED' END)
 ORDER BY r.refund_id;                                                                   -- ix_refund_open
-- job 시작 (별도 트랜잭션): INSERT INTO job (project_id, job_type, status, target_count) VALUES (:p, 'REFUND', 'RUNNING', :n) RETURNING job_id
```
각 refund_id마다 `txTemplate` (잠금 순서 pledge → refund → wallet):
```sql
SELECT pay.pledge_id, pay.member_id, pay.amount FROM refund r JOIN payment pay USING (payment_id) WHERE r.refund_id = :rid;
SELECT status FROM pledge WHERE pledge_id = :pledgeId FOR UPDATE;
SELECT status FROM refund WHERE refund_id = :rid FOR UPDATE;          -- DONE 이면 아무것도 안 하고 성공 처리 (TS-09)
-- faultInjector.beforeRefund → ledger.move(REFUND, 보관 지갑, 원결제 회원 지갑, amount, TransferCause.refund(rid))
UPDATE refund SET status = 'DONE', attempt_count = attempt_count + 1, last_error = NULL, completed_at = clock_timestamp() WHERE refund_id = :rid;
UPDATE pledge SET status = 'REFUNDED' WHERE pledge_id = :pledgeId AND status = 'PAID';
```
실패 시 그 건만 롤백 → `requiresNewTx`로 `UPDATE refund SET status = 'FAILED', attempt_count = attempt_count + 1, last_error = LEFT(:message, 500) WHERE refund_id = :rid AND status <> 'DONE'`. 끝나면(별도 트랜잭션) job의 completed/failed 건수, `DONE`/`PARTIAL_FAIL`, ended_at 갱신. 완료 환불 재지급 방지: 대상 제외 + 잠금 후 재확인 + `uq_transfer_refund` 3중 방어.

### D.3.4 정산 지급 (D-06, SIR-06) — 정산 1건당 1 트랜잭션
`payPending()`은 PENDING, 관리자 재실행은 PENDING·FAILED. 앞뒤로 SETTLE job(target 1).
```sql
SELECT s.settlement_id, s.project_id, s.status, s.fee_amount, s.net_amount, p.team_id
  FROM settlement s JOIN project p ON p.project_id = s.project_id
 WHERE s.settlement_id = :sid FOR UPDATE OF s;                          -- PAID 면 종료 (재실행해도 추가 지급 없음)
-- recipient = teamAuthorization.currentLeaderOf(team_id)   ← 지급 시점의 대표
-- faultInjector.beforePayout(sid)
-- ledger.moveAll([ FEE: 보관 → 플랫폼 fee_amount (0원이면 생략), PAYOUT: 보관 → 대표 net_amount ], TransferCause.settlement(sid))
UPDATE settlement SET status = 'PAID', recipient_member_id = :recipient, paid_at = clock_timestamp(), last_error = NULL WHERE settlement_id = :sid;
-- 검증: 보관 지갑 잔액 == 0 아니면 예외 → 롤백
```
실패 시 `requiresNewTx`로 `UPDATE settlement SET status = 'FAILED', last_error = LEFT(:message, 500) WHERE settlement_id = :sid AND status <> 'PAID'`.

### D.3.5 리워드 지급 (D-07~D-09)
2026-12-05 정책 확정: [리워드 정책](development/d-reward-policy.md). 모든 동작은 `requireProjectMember`를 검사한다. **변경 동작**은 프로젝트 SUCCEEDED·RELEASED(아니면 `REWARD_NOT_ALLOWED`), 대상 pledge_benefit GRANTED & pledge PAID를 요구한다. 조회·CSV는 ONGOING에서도 PAID+GRANTED를 읽을 수 있고 rewardEnabled=false다. 실패·반려·시작 전 상태는 빈 대상이며 CSV는 헤더만 반환한다. SUCCEEDED/RELEASED의 rewardEnabled=true는 정산 지급 여부와 독립적이다. 아래 SQL은 대상 조회의 기본형이며 운영 조회 SQL은 프로젝트 상태 조건도 같은 문장에 포함한다.
```sql
-- D-07 혜택별 후원자 (자기 팀 프로젝트만, 완료 후원만) — ix_pledge_benefit_group
SELECT pl.pledge_id, m.name, m.email, pl.amount, pl.pledged_at, pb.min_amount,
       d.delivery_id, d.method, d.status AS delivery_status, d.code_url, d.memo, d.delivered_at,
       (SELECT COUNT(*) FROM email_log e WHERE e.delivery_id = d.delivery_id) AS attempts
  FROM pledge_benefit pb
  JOIN pledge pl ON pl.pledge_id = pb.pledge_id
  JOIN member m  ON m.member_id = pl.member_id
  LEFT JOIN delivery d ON d.pledge_id = pb.pledge_id AND d.project_id = pb.project_id AND d.min_amount = pb.min_amount
 WHERE pb.project_id = :p AND pb.min_amount = :minAmount AND pb.status = 'GRANTED' AND pl.status = 'PAID'
   AND (:filter = 'ALL' OR (:filter = 'UNDELIVERED' AND d.delivery_id IS NULL) OR d.status = :filter)
 ORDER BY pl.pledged_at, pl.pledge_id;
-- 그룹별 건수
SELECT pb.min_amount, b.name, COUNT(*) AS total, COUNT(*) FILTER (WHERE d.delivery_id IS NULL) AS undelivered
  FROM pledge_benefit pb JOIN pledge pl ON pl.pledge_id = pb.pledge_id
  JOIN benefit b ON b.project_id = pb.project_id AND b.min_amount = pb.min_amount
  LEFT JOIN delivery d ON d.pledge_id = pb.pledge_id AND d.project_id = pb.project_id AND d.min_amount = pb.min_amount
 WHERE pb.project_id = :p AND pb.status = 'GRANTED' AND pl.status = 'PAID'
 GROUP BY pb.min_amount, b.name ORDER BY pb.min_amount;
-- 발송 1건 (개별·일괄 공통): 모의 발송 결과를 먼저 구한 뒤
INSERT INTO delivery (pledge_id, project_id, min_amount, method, code_url, memo, status, delivered_by, delivered_at)
VALUES (:pledgeId, :p, :minAmount, 'EMAIL', :codeUrl, :memo, :status, :me, clock_timestamp())
ON CONFLICT (pledge_id, project_id, min_amount) DO NOTHING RETURNING delivery_id;    -- 결과 없음 → 이미 지급 → 건너뜀/ALREADY_DELIVERED
INSERT INTO email_log (delivery_id, attempt_no, recipient_email, subject, body, result) VALUES (:deliveryId, 1, :email, :subject, :body, :result);
-- 외부 지급: method 'DIRECT', status 'DIRECT_DONE', email_log 없음
-- 재발송 (EMAIL 만)
SELECT method, code_url FROM delivery WHERE delivery_id = :d FOR UPDATE;
SELECT COALESCE(MAX(attempt_no), 0) + 1 FROM email_log WHERE delivery_id = :d;
INSERT INTO email_log (...) VALUES (:d, :nextAttempt, ...);
UPDATE delivery SET status = :status, delivered_by = :me, delivered_at = clock_timestamp() WHERE delivery_id = :d;
```
- 일괄 입력: 미지급 후원자(후원일·후원 ID순)에 입력 순서대로 코드 배정, 기존 지급은 제외하고 코드를 소모하지 않는다. 한 트랜잭션. assigned=신규 배정 수, skipped=그룹의 기존 지급 유효 대상 수, leftoverCodes=미사용 입력 코드 수. 이메일 FAILED도 배정된 건이므로 재발송으로 처리한다. 코드 일괄 배정은 구현 대기이며 [Q3 요청 키 확장](development/d-reward-q3-proposal.md)은 A/C 협의 전 공통 계약을 바꾸지 않는다.
- `MockMailSender.send(to, subject, body, attemptNo)`: 실제 SMTP 없음(요구사항 1.6). `to`에 `app.mail.mock-fail-marker`(`+fail`)가 있고 attemptNo = 1이면 FAILED, 그 외 SUCCESS → "발송 실패 → 재발송 성공" 시연 가능.
- 제목 `[단국 Launch] {프로젝트명} 리워드 안내`, 본문에 혜택명·코드/링크·"사이트의 내 후원에서도 확인할 수 있습니다". email_log는 수정·삭제 금지(트리거).

### D.3.6 운영 조회 (관리자)
```sql
-- 판정된 프로젝트 목록
SELECT p.project_id, p.name, p.judged_at, p.goal_amount, p.confirmed_amount, p.status,
       COUNT(r.refund_id) FILTER (WHERE r.status = 'PENDING') AS refund_pending,
       COUNT(r.refund_id) FILTER (WHERE r.status = 'DONE')    AS refund_done,
       COUNT(r.refund_id) FILTER (WHERE r.status = 'FAILED')  AS refund_failed,
       s.settlement_id, s.status AS settlement_status
  FROM project p
  LEFT JOIN pledge pl  ON pl.project_id = p.project_id
  LEFT JOIN payment pay ON pay.pledge_id = pl.pledge_id
  LEFT JOIN refund r   ON r.payment_id = pay.payment_id AND r.reason = 'FUNDING_FAILED'
  LEFT JOIN settlement s ON s.project_id = p.project_id
 WHERE p.judged_at IS NOT NULL
 GROUP BY p.project_id, s.settlement_id
 ORDER BY p.judged_at DESC
 LIMIT :size OFFSET :offset;
```
정합성: Part 1 10절 IC-1~IC-4를 그대로 실행해 항목별 위반 행을 돌려준다.

## D.4 백엔드 — API 명세

| 메서드 · 경로 | 요청 | 성공 응답 | 주요 오류 |
|---|---|---|---|
| GET `/api/manage/projects/{projectId}/settlement` | — | 200 `SettlementView` (아래) | 403 |
| GET `/api/manage/projects/{projectId}/rewards/groups` | — | 200 `{rewardEnabled, groups:[{minAmount, name, total, undelivered}]}` | 403 |
| GET `/api/manage/projects/{projectId}/rewards?minAmount=&filter=ALL` | filter: ALL·UNDELIVERED·SENT·FAILED·DIRECT_DONE | 200 `[RewardRow]` = `{pledgeId, name, email, amount, pledgedAt, minAmount, deliveryId, method, deliveryStatus, codeUrl, memo, deliveredAt, attempts}` | 403 |
| POST `/api/manage/projects/{projectId}/rewards` | `{pledgeId, minAmount, method: EMAIL·DIRECT, codeUrl?(≤500, EMAIL은 필수), memo?(≤500)}` | 201 `RewardRow` | 403, 409 REWARD_NOT_ALLOWED, 409 ALREADY_DELIVERED |
| POST `/api/manage/projects/{projectId}/rewards/bulk` | `{minAmount, codes:[...](1~500개)}` | 200 `{assigned, skipped, leftoverCodes}` | 403, 409 REWARD_NOT_ALLOWED |
| POST `/api/manage/projects/{projectId}/rewards/bulk-direct` | `{minAmount, pledgeIds:[...]}` | 200 `{done, skipped}` | 403, 409 |
| POST `/api/manage/projects/{projectId}/rewards/{deliveryId}/resend` | — | 200 `RewardRow` | 403, 409 NOT_EMAIL_DELIVERY |
| PUT `/api/manage/projects/{projectId}/rewards/{deliveryId}` | `{codeUrl, memo, resend: bool}` | 200 `RewardRow` | 403 |
| GET `/api/manage/projects/{projectId}/rewards.csv?minAmount=` | — | 200 `text/csv; charset=UTF-8` (BOM, `Content-Disposition: attachment; filename="rewards_{id}_{min}.csv"`), 열: 이름,이메일,후원금액,후원일,혜택,지급상태,코드/링크 | 403 |
| GET `/api/admin/operations?page=0&size=20` | — | 200 `Page<{projectId, name, judgedAt, goalAmount, confirmedAmount, status, refund:{pending, done, failed}, settlementId, settlementStatus}>` | |
| GET `/api/admin/operations/projects/{projectId}` | — | 200 `{project:{...}, refunds:[{refundId, memberName, amount, status, attemptCount, lastError, completedAt}], settlement: {...} | null, settlementItems:[{paymentId, memberName, amount}], settlementTransfers:[{type, amount, occurredAt, toName}], jobs:[{jobId, jobType, status, targetCount, completedCount, failedCount, startedAt, endedAt}]}` | 404 |
| POST `/api/admin/refunds/{refundId}/retry` | — | 200 `{completed, failed}` | 409 NOT_RETRYABLE(DONE) |
| POST `/api/admin/operations/projects/{projectId}/refunds/retry` | — | 200 `{completed, failed}` | |
| POST `/api/admin/settlements/{settlementId}/retry` | — | 200 `{status, lastError}` | 409 NOT_RETRYABLE(PAID) |
| GET `/api/admin/integrity` | — | 200 `[{code: "IC-1"…"IC-4", title, ok, violations:[{...행}]}]` | |

```json
// SettlementView
{ "projectId": 12, "status": "SUCCEEDED", "goalAmount": 150000, "confirmedAmount": 180000, "judgedAt": "...",
  "isLeader": true, "releasedAt": null, "releaseUrl": null,
  "settlement": { "settlementId": 7, "grossAmount": 180000, "feeRate": 0.06, "feeAmount": 10800, "netAmount": 169200,
                  "status": "PAID", "paidAt": "...", "recipientName": "강동규", "lastError": null } ,
  "refundProgress": null,            // FAILED 이면 {"total": 3, "done": 2, "pending": 0, "failed": 1}
  "jobs": [ {"jobType": "CLOSE", "status": "DONE", "startedAt": "...", "endedAt": "..."} ] }
```

## D.5 프론트엔드 — 화면 명세

### D.5.1 펀딩 결과·정산·출시 `/manage/projects/:projectId/settlement` (UI-09, ManageLayout)
- 상단 A의 `ProjectManageHeader`.
- 판정 전(ONGOING 등): "모집 종료 후 결과가 표시됩니다" + 마감 시각.
- 결과 요약 카드 3개: 목표 금액, 확정 후원액(달성률), 결과 배지.
- 성공: 정산 카드 — 총액, 수수료율 6%, 수수료(원 미만 버림), **대표 지급액**, 정산 상태 배지, 지급 일시, 수령인. 계산식 안내 "180,000원 × 6% = 10,800원(버림) → 지급 169,200원". FAILED 정산이면 "지급 실패 – 관리자 확인 중". `data-testid=settlement-net`.
- 실패: "목표 미달 — 후원금 전액 반환" + 환불 진행 `ProgressBar`(done/total) + 실패 건수.
- 출시·공개 카드(정산과 분리 표시): SUCCEEDED이고 `isLeader`면 링크(선택) 입력 + "출시·공개 등록"(A의 `useReleaseMutation`, ConfirmDialog "서비스 오픈·공연 개막·출간 등 출시·공개를 등록합니다"), 팀원에게는 "대표만 등록할 수 있습니다". RELEASED면 출시 일시·링크. `data-testid=release-button`.
- 처리 이력: job 표.

### D.5.2 리워드 지급 `/manage/projects/:projectId/rewards` (UI-08, ManageLayout)
- `rewardEnabled=false`면 상단 안내 "펀딩 성공 후 리워드를 지급할 수 있습니다"와 함께 목록만 읽기 전용.
- 혜택 그룹 탭(그룹명 + "미지급 N/전체 M" 배지). 탭 안:
  - 툴바: 상태 필터(Select), "CSV 내려받기"(axios `responseType: 'blob'` → 파일 저장), "코드 일괄 입력"(모달: textarea 한 줄에 하나 + 미리보기 "미지급 N명에게 차례대로 배정됩니다" → 결과 Toast "배정 N, 건너뜀 M, 남은 코드 K"), "선택 외부 지급 완료"(체크한 미지급 행).
  - 표: 체크박스, 이름, 이메일, 후원액, 후원일, 지급 상태 배지, 코드·링크, 발송 횟수, 동작(미지급: "코드 입력·발송" 인라인 입력 + 발송 / "외부 지급 완료", 발송 실패: "재발송", 지급됨: "수정"(모달: 코드·메모 + 재발송 체크)).
  - 성공 시 `['rewards', projectId]` 무효화.
- `data-testid`: `reward-tab-{minAmount}`, `reward-bulk-open`, `reward-bulk-codes`, `reward-bulk-submit`, `reward-resend-{deliveryId}`, `reward-csv`.

### D.5.3 관리자 운영 `/admin/operations`, `/admin/operations/projects/:projectId` (UI-10, AdminLayout)
- 목록 표: 프로젝트명, 판정 일시, 목표, 확정 금액, 결과 배지, 환불(대기·완료·실패 숫자 배지, 실패>0이면 빨강), 정산 상태. 행 클릭 → 상세.
- 상세: 요약 카드, **환불 탭**(표: 후원자, 금액, 상태, 시도 횟수, 마지막 오류, 완료 일시, 행별 "재실행" — DONE은 비활성 / 상단 "실패·대기 전체 재실행"), **정산 탭**(총액·수수료·지급액·수령인·상태·오류 + "지급 재실행"(FAILED·PENDING일 때) + 포함 결제 표 + FEE·PAYOUT 원장 표), **작업 이력 탭**(job 표). 재실행은 ConfirmDialog 후 실행, 결과 Toast, 상세 재조회. `data-testid`: `refund-retry-all`, `refund-retry-{refundId}`, `settlement-retry`.
- `/admin/integrity`: 4개 카드(IC-1 지갑 잔액 = 원장, IC-2 정원 = 남은 자리 + 부여, IC-3 보관 지갑 = 유효 후원액, IC-4 수수료 산식·포함 결제·원장). 정상은 초록 "정상 (0건)", 위반은 빨강 "불일치 N건" + 위반 행 표. "다시 검사" 버튼. `data-testid=integrity-{IC-1}` 등.

## D.6 시연 데이터 로더 (`@Profile("demo")`, Phase 3) — 13장 시연·E2E의 전제
`DemoDataLoader implements ApplicationRunner` — **반드시 각 역할의 서비스를 호출해서** 만든다(원장과 잔액 일치). 직접 INSERT 금지. member가 관리자 1명뿐일 때만 실행.
1. 회원 8명(`s1@dankook.ac.kr`~, 비밀번호 `demo1234!`) 가입 + 각 300,000원 충전. 1명은 `s7+rf@dankook.ac.kr`, 1명은 `s8+fail@dankook.ac.kr`.
2. 팀 2개(대표 + 팀원 1).
3. 프로젝트 작성 → 심사 요청 → 관리자 승인 → `startDueProjects()`로 시작:
   - P1 누적형, 혜택 3,000 / 10,000 / 20,000(정원 10), 마감 7일 후 (시연 8·9)
   - P2 택1형, 같은 혜택 (TS-01b)
   - P3 목표 150,000원, 마감 3분 후, 60,000원 × 3명(`s8+fail` 포함) → 성공·정산·리워드 시연(11~14)
   - P4 목표 1,000,000원, 마감 4분 후, `+rf` 포함 3명 후원 → 실패, 1건 환불 실패 → 관리자 재실행(15)
   - P5 정원 1 혜택 프로젝트 (10단계 동시 후원)
4. DRAFT 1개, IN_REVIEW 1개, 보완 요청 이력 프로젝트 1개.
5. 실행: `./gradlew bootRun --args='--spring.profiles.active=demo'`. 계정 목록을 README "시연 계정" 표로 정리.

## D.7 백업·복구 (8장 근거) — `ops/backup.sh`, `ops/restore.md`
```bash
#!/usr/bin/env bash
# 매일 00:00 (cron: 0 0 * * *) 전체 백업 — 요구사항 5.5
set -euo pipefail
pg_dump -h "${DB_HOST:-localhost}" -U launch -d launch -Fc -f "/backup/launch_$(date +%F).dump"
find /backup -name 'launch_*.dump' -mtime +14 -delete     # 14일 보관
```
`restore.md`: `createdb launch_restore` → `pg_restore -d launch_restore launch_YYYY-MM-DD.dump` → IC-1~IC-4 0행 확인 → 실패·대기 환불·정산은 관리자 재실행. 실제 복구 리허설 소요 시간과 IC 결과를 8장에 기록.

## D.8 테스트 목록

| 테스트 | 확인 내용 |
|---|---|
| `D02_refundImmediately_원납부자`, `D02_중복_409` | REG_FEE 반환은 플랫폼 → 원납부자 / 두 번째 ALREADY_REFUNDED |
| `D01_판정_재실행_무변화` | 두 번 실행해도 상태·금액 그대로 |
| **`TS04_진행중후원_포함_마감후후원_거부`** | end_at = 지금+2초. 스레드1: `tx.execute(s -> { pledgeTxService.pledge(cmd); Thread.sleep(1500); })`(B 트랜잭션에 합류해 FOR SHARE 유지). 스레드2: end_at 경과 후 `closeDueProjects()` → 스레드1 커밋까지 대기 후 그 후원 포함 집계. 이후 새 후원 → PROJECT_NOT_OPEN |
| **`TS07_성공정산_수수료`** | 150,000 목표, 60,000 × 3 → SUCCEEDED, fee 10,800·net 169,200, item 3건, 지급 후 대표 +169,200·플랫폼 +10,800·보관 0, FEE 1·PAYOUT 1, 재실행 시 추가 transfer 0 |
| `D06_위임후_지급시점대표`, `D06_지급실패_재실행` | 수령인 = 새 대표 / 고장 주입 → FAILED → 재실행 PAID |
| **`TS08_환불1건오류_재실행`** | 3건 중 1건 고장 → DONE 2·FAILED 1, job PARTIAL_FAIL → 재실행 → DONE 3, 환불 총액 = confirmed, 등록비 반환 없음 |
| **`TS09_같은환불_동시실행`** | `Concurrency.run(2)` → 잔액 1회 증가, transfer(REFUND) 1 |
| `D08_성공전_지급불가` | ONGOING·FAILED에서 409 REWARD_NOT_ALLOWED |
| **`TS10_일괄입력_2회`** | 미지급 5명 + 코드 5개 → (assigned,skipped,leftoverCodes)=(5,0,0) / 새 작업으로 다시 5개 → (0,5,5). 같은 키 네트워크 재전송은 최초 (5,0,0)를 반환하고 추가 지급/로그 0건인 별도 테스트로 구분. 요청 키 계약은 V301/V401 및 q3-implementation.md의 구현을 따른다 |
| `D09_발송실패_재발송`, `D09_CSV`, `D07_타팀_403` | `+fail` → FAILED·log 1 → 재발송 SENT·log 2 / BOM·헤더·행 수 |
| API | 모든 엔드포인트 MockMvc 성공 + 대표 오류, 관리자 API는 USER로 403 |
| 마지막 | IC-1~IC-4 0행 |
| 프론트 확인 | 13장 11·12·13·15·16단계, 시연 데이터 로더로 처음부터 끝까지 |

## D.9 물리적 설계서 담당 섹션

| 파일 | 쓸 내용 |
|---|---|
| `03-1-base-d.md` + `10-q3-bulk.md` | 기존 6개 및 Q3 reward_batch 컬럼 정의표 + DDL, delivery의 pledge_benefit 복합 FK, email_log 복합 PK, `uq_settlement_item_payment` 추가 이유, `ck_settlement_amounts`의 FLOOR 산식 |
| `03-2-derived-d.md` | confirmed_amount(마감 시점 고정), fee/net(지급 당시 감사 기록), job 건수(현황 조회 속도) — 개념 설계서 9.4와 연결 |
| `03-3-constraints-d.md` | BR-11·12·13·15·17, SIR-04·05·06·08 → 구현 대응표 |
| `04-1-transactions-d.md` | 마감, 환불 실행, 정산 지급, 운영 조회, 혜택별 후원자, 발송·재발송, 일괄 입력, CSV — 교차표 + 빈도 |
| `04-3-indexes-d.md` | ix_refund_open·ix_settlement_open(작업 대상만 담는 부분 인덱스), ix_delivery_group_status, ix_job_project_started, ix_project_ongoing_end — 해당 API·배치, EXPLAIN |
| `04-4-disk-d.md` + **`04-4-total.md`** | 기존 D 6개 및 Q3 reward_batch, 전체 20개 테이블·인덱스의 동일 조건 합성 실측과 1년·3년 가정 기반 예상 |
| `04-5-concurrency-d.md` | 마감 FOR UPDATE와 후원 FOR SHARE 시간축 그림, 환불·정산 잠금 순서와 3중 중복 방지, TS-04·07·08·09 결과 |
| `05-views-d.md` | 개발팀 뷰(혜택별 후원자, 정산), 관리자 뷰(환불 현황, 정합성)와 API (`V401__d_views.sql`에 `v_refund_progress` 선택) |
| `07-redundancy-d.md` | confirmed_amount·fee/net·job 건수 저장의 장단점 |
| `08-operations.md` | 백업·복구 절차와 리허설 결과, 정합성 SQL 4종과 실행 시점, 모니터링 지표(`pg_stat_statements`, 잠금 대기, 실패 환불·정산 건수), **4명의 TS 결과 종합표** |

## D.10 완료 기준 (2026-12-09 대조)

- [x] RefundService main 머지·임시 구현 삭제. 원문의 5일차는 계획 목표이며 실제 일정 준수 여부를 이 체크로 추정하지 않는다.
- [x] D-01~D-10 API 및 UI-08·09·10, 실제 A/B/C 연동. 마감은 fixedDelay 60초이며 지연 상한 1분을 보장하지 않는다.
- [x] 실제 서비스 기반 demo 로더로 13장 1~17단계 연속 시연, 실패·스킵 0건 기록.
- [x] D.8 및 TS-07~10 근거 취합. 테스트별 fixture·실제 브라우저 검증 범위를 분리했다.
- [x] D.9 원고·디스크 합계·8장 저장소 인계 및 A 통합본 반영. 후속 Q3 확장으로 D 7개/전체 20개 테이블이며 기존 6/19개 설명은 최초 설계 기준이다.

현재 추적표와 최신 추가 검증은 [d-final-handoff.md](development/d-final-handoff.md), [d-execution-plan.md](development/d-execution-plan.md)를 따른다. 이 체크는 관련 이슈를 닫거나 원격 PR을 머지하는 지시가 아니다.
