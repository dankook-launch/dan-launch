# 단국 Launch

단국대 학생 팀이 제작비를 모으는 **목표 달성형 펀딩 웹사이트**입니다.
디지털 제품, 공연, 출판, 행사 프로젝트를 올리고, 목표 금액을 채우면 정산받고 채우지 못하면 후원자 전원에게 환불합니다.

데이터베이스설계 과목 팀 프로젝트입니다. (지도교수: 나연묵) 실제 결제는 없으며 가상 잔액을 충전해 후원합니다.

## 주요 기능

- **후원자**: 프로젝트 탐색, 잔액 충전, 후원과 취소, 받은 리워드 확인
- **개발팀**: 팀 관리, 프로젝트와 혜택 작성, 심사 요청, 정산 조회, 리워드 지급
- **관리자**: 프로젝트 심사, 환불·정산 실패 건 재실행, 플랫폼 수입 조회, 데이터 정합성 검사

### 프로젝트 진행 과정

```mermaid
flowchart LR
    DRAFT[작성 중] -->|심사 요청| REVIEW[심사 중]
    REVIEW -->|보완 요청| DRAFT
    REVIEW -->|반려, 등록비 환불| REJECTED[반려]
    REVIEW -->|승인| APPROVED[승인]
    APPROVED -->|시작 시각| ONGOING[모집 중]
    ONGOING -->|목표 달성| SUCCEEDED[성공]
    ONGOING -->|목표 미달| FAILED[실패, 전액 환불]
    SUCCEEDED -->|수수료 6% 제외 후 정산| PAID[대표에게 지급]
    SUCCEEDED -->|출시 등록| RELEASED[출시]
```

모집 시작, 마감 판정, 환불, 정산은 스케줄러가 자동으로 처리합니다.

## 서비스 화면

시연용 데이터로 실행한 화면입니다.

| 프로젝트 탐색 | 프로젝트 상세 |
|:---:|:---:|
| ![프로젝트 탐색](docs/images/explore.png) | ![프로젝트 상세](docs/images/detail.png) |
| **후원 확인** | **내 지갑** |
| ![후원 확인](docs/images/pledge.png) | ![내 지갑](docs/images/wallet.png) |
| **펀딩 결과와 정산 (개발팀)** | **리워드 지급 (개발팀)** |
| ![정산](docs/images/settlement.png) | ![리워드 지급](docs/images/rewards.png) |
| **실패한 환불 재실행 (관리자)** | **정합성 검사 (관리자)** |
| ![환불 운영](docs/images/refunds.png) | ![정합성 검사](docs/images/integrity.png) |

## 데이터베이스 설계

요구사항에서 물리 설계까지 단계별로 진행했고, 각 단계의 결과를 다음 단계로 이어 갔습니다.

<table>
  <tr>
    <th nowrap>단계</th>
    <th nowrap>주요 결정</th>
    <th nowrap>결과</th>
  </tr>
  <tr>
    <td nowrap>개념 설계</td>
    <td>네 영역의 뷰를 설계한 뒤 하나로 통합</td>
    <td>엔터티 17개, 서브클래스 1개, 관계 31개</td>
  </tr>
  <tr>
    <td nowrap>논리 설계</td>
    <td>약한 엔터티와 관계를 릴레이션으로 변환, 중복 요청을 막는 <code>request_key</code> 추가</td>
    <td>릴레이션 19개</td>
  </tr>
  <tr>
    <td nowrap>물리 설계</td>
    <td>자료형, 인덱스, 트리거 적용, 일괄 지급 결과를 남기는 <code>reward_batch</code> 추가</td>
    <td>테이블 20개, 뷰 2개</td>
  </tr>
</table>

### 1. 개념적 스키마

Chen 표기법으로 그린 통합 개념 스키마입니다. 이중 사각형은 약한 엔터티, 이중선은 전체 참여를 뜻합니다.

![통합 개념 스키마](docs/images/conceptual-schema.png)

- **약한 엔터티**는 팀원, 심사이력, 혜택그룹, 후원혜택, 발송이력입니다. 예를 들어 팀원은 합류일시를 부분 키로 가져, 탈퇴 후 다시 합류해도 이전 기록이 남습니다.
- **관리자**는 회원의 서브클래스입니다.
- **결제와 거래내역**을 나눴습니다. 결제는 회원이 돈을 낸 사건이고, 거래내역은 그 결과로 지갑 잔액이 바뀐 기록입니다.

### 2. 논리적 스키마

개념 스키마를 19개 릴레이션으로 변환했습니다. <ins>밑줄</ins>은 기본 키입니다.

**회원·팀·프로젝트**

| 릴레이션 | 속성 | 외래 키 |
|---|---|---|
| **member** | <ins>member_id</ins>, email, password_hash, name, department, role, privacy_consent_at, created_at | - |
| **team** | <ins>team_id</ins>, name, description, created_on | - |
| **team_member** | <ins>team_id</ins>, <ins>member_id</ins>, <ins>joined_at</ins>, role, status, left_at | team_id → team<br>member_id → member |
| **project** | <ins>project_id</ins>, team_id, name, tagline, category, image_url, video_url, demo_url, problem_description, progress_stage, goal_amount, start_at, end_at, release_due_date, status, benefit_policy, fee_rate, confirmed_amount, judged_at, released_at, release_url | team_id → team |
| **review** | <ins>project_id</ins>, <ins>review_round</ins>, requested_by, requested_at, reviewer_id, decision, reason, decided_at | project_id → project<br>requested_by → member<br>reviewer_id → member |
| **notice** | <ins>notice_id</ins>, project_id, author_id, title, body, created_at | project_id → project<br>author_id → member |

**혜택·후원**

| 릴레이션 | 속성 | 외래 키 |
|---|---|---|
| **benefit** | <ins>project_id</ins>, <ins>min_amount</ins>, name, description, capacity, remaining | project_id → project |
| **pledge** | <ins>pledge_id</ins>, member_id, project_id, amount, status, pledged_at, canceled_at | member_id → member<br>project_id → project |
| **pledge_benefit** | <ins>pledge_id</ins>, <ins>project_id</ins>, <ins>min_amount</ins>, status | (project_id, min_amount) → benefit<br>(pledge_id, project_id) → pledge |

**지갑·결제·원장**

| 릴레이션 | 속성 | 외래 키 |
|---|---|---|
| **wallet** | <ins>wallet_id</ins>, owner_type, member_id, project_id, balance | member_id → member<br>project_id → project |
| **payment** | <ins>payment_id</ins>, member_id, type, amount, project_id, pledge_id, paid_at | member_id → member<br>project_id → project<br>pledge_id → pledge |
| **transfer** | <ins>transfer_id</ins>, type, amount, occurred_at, from_wallet_id, to_wallet_id, payment_id, refund_id, settlement_id | from_wallet_id → wallet<br>to_wallet_id → wallet<br>payment_id → payment<br>refund_id → refund<br>settlement_id → settlement |
| **request_key** | <ins>request_key</ins>, member_id, action, status, result_type, result_id, created_at, updated_at | member_id → member |

**마감·환불·정산·리워드**

| 릴레이션 | 속성 | 외래 키 |
|---|---|---|
| **job** | <ins>job_id</ins>, project_id, job_type, status, target_count, completed_count, failed_count, started_at, ended_at | project_id → project |
| **refund** | <ins>refund_id</ins>, payment_id, amount, reason, status, attempt_count, last_error, completed_at | payment_id → payment |
| **settlement** | <ins>settlement_id</ins>, project_id, recipient_member_id, gross_amount, fee_rate, fee_amount, net_amount, status, paid_at, last_error | project_id → project<br>recipient_member_id → member |
| **settlement_item** | <ins>settlement_id</ins>, <ins>payment_id</ins>, included_amount | settlement_id → settlement<br>payment_id → payment |
| **delivery** | <ins>delivery_id</ins>, pledge_id, project_id, min_amount, method, code_url, memo, status, delivered_by, delivered_at | (pledge_id, project_id, min_amount) → pledge_benefit<br>delivered_by → member |
| **email_log** | <ins>delivery_id</ins>, <ins>attempt_no</ins>, recipient_email, subject, body, result, sent_at | delivery_id → delivery |

개념을 릴레이션으로 옮기며 내린 결정입니다.

| 대상 | 결정 |
|---|---|
| 관리자 서브클래스 | 별도 릴레이션 없이 `member.role`로 흡수 |
| 후원혜택 | 후원과 혜택그룹을 가리키는 `pledge_benefit`의 두 복합 외래 키가 `project_id`를 공유해, 다른 프로젝트의 혜택이 연결되는 것을 차단 |
| 약한 엔터티 | 소유 엔터티의 키와 부분 키를 합쳐 기본 키로 사용 (예: `benefit(project_id, min_amount)`) |
| 정산포함 관계 | 관계 속성인 포함금액과 함께 `settlement_item`으로 변환 |
| 지갑 소유자 | `owner_type`으로 구분하고 회원·프로젝트 외래 키 중 해당하는 것만 채움 |
| 모금액, 후원자 수 | 저장하지 않고 뷰 `v_project_progress`로 계산 |
| 지갑 잔액, 남은 자리 | 동시 요청을 한 번의 `UPDATE`로 처리하려고 의도적으로 중복 저장. [정합성 검사](#정합성-검사)로 검증 |

### 3. 물리적 스키마

PostgreSQL 16에 구현한 최종 ERD입니다. 가독성을 위해 일부 참조선은 생략하고 `FK`로 표시했습니다.

![최종 ERD](docs/images/erd.png)

논리 설계 이후 `reward_batch` 테이블과 `request_key`의 `input_hash`, `failure_json` 컬럼을 추가했습니다. 같은 요청이 다시 왔을 때 내용이 같은지 확인하고 처음 결과를 그대로 돌려주기 위해서입니다.

20개 테이블에 외래 키 36개와 `CHECK` 제약 60개를 두어, 애플리케이션에 실수가 있어도 잘못된 데이터가 저장되지 않게 했습니다.

| 기법 | 적용한 곳 | 이유 |
|---|---|---|
| 부분 유니크 인덱스 | 팀당 활동 중인 대표 1명, 프로젝트당 대기 중인 심사 1건, 플랫폼 지갑 1개 | 조건부 유일성을 DB에서 보장 |
| 부분 인덱스 | 모집 중인 프로젝트, 처리되지 않은 환불과 정산 | 필요한 상태의 행만 색인해 크기 축소 |
| 커버링 인덱스 | `pledge(project_id, status) INCLUDE (amount)` | 테이블을 읽지 않고 모금액 합산 |
| 트리거 | `transfer`, `email_log` | 이력의 수정과 삭제 차단 |
| `fillfactor = 80` | `project`, `benefit`, `wallet` | 자주 수정되는 행의 갱신 비용 절감 |

커버링 인덱스를 쓰도록 모금 현황 뷰를 개선한 결과, 합성 데이터 기준으로 읽은 페이지가 163개에서 13개로, 실행 시간이 0.999ms에서 0.293ms로 줄었습니다. ([측정 기록](docs/physical-design/04-3-indexes-b.md))

<details>
<summary><b>테이블별 컬럼과 자료형 보기</b></summary>

영역별로 나누어 그렸으며, 다른 영역의 테이블을 가리키는 외래 키는 선 없이 `FK`로만 표시했습니다.

**회원·팀·프로젝트**

```mermaid
erDiagram
    member {
        bigint member_id PK
        varchar(100) email UK
        varchar(100) password_hash
        varchar(30) name
        varchar(50) department
        varchar(10) role
        timestamptz privacy_consent_at
        timestamptz created_at
    }
    team {
        bigint team_id PK
        varchar(50) name
        varchar(500) description
        date created_on
    }
    team_member {
        bigint team_id PK, FK
        bigint member_id PK, FK
        timestamptz joined_at PK
        varchar(10) role
        varchar(10) status
        timestamptz left_at
    }
    project {
        bigint project_id PK
        bigint team_id FK
        varchar(100) name
        varchar(200) tagline
        varchar(20) category
        varchar(500) image_url
        varchar(500) video_url
        varchar(500) demo_url
        text problem_description
        varchar(20) progress_stage
        bigint goal_amount
        timestamptz start_at
        timestamptz end_at
        date release_due_date
        varchar(20) status
        varchar(20) benefit_policy
        numeric fee_rate
        bigint confirmed_amount
        timestamptz judged_at
        timestamptz released_at
        varchar(500) release_url
    }
    review {
        bigint project_id PK, FK
        integer review_round PK
        bigint requested_by FK
        timestamptz requested_at
        bigint reviewer_id FK
        varchar(10) decision
        varchar(500) reason
        timestamptz decided_at
    }
    notice {
        bigint notice_id PK
        bigint project_id FK
        bigint author_id FK
        varchar(100) title
        text body
        timestamptz created_at
    }
    team ||--o{ team_member : "team_id"
    member ||--o{ team_member : "member_id"
    team ||--o{ project : "team_id"
    project ||--o{ review : "project_id"
    member ||--o{ review : "requested_by"
    member |o--o{ review : "reviewer_id"
    project ||--o{ notice : "project_id"
    member ||--o{ notice : "author_id"
```

**혜택·후원**

```mermaid
erDiagram
    benefit {
        bigint project_id PK, FK
        bigint min_amount PK
        varchar(50) name
        varchar(1000) description
        integer capacity
        integer remaining
    }
    pledge {
        bigint pledge_id PK
        bigint member_id FK
        bigint project_id FK
        bigint amount
        varchar(10) status
        timestamptz pledged_at
        timestamptz canceled_at
    }
    pledge_benefit {
        bigint pledge_id PK, FK
        bigint project_id PK, FK
        bigint min_amount PK, FK
        varchar(10) status
    }
    benefit ||--o{ pledge_benefit : "project_id, min_amount"
    pledge ||--o{ pledge_benefit : "pledge_id, project_id"
```

**지갑·결제·원장**

```mermaid
erDiagram
    wallet {
        bigint wallet_id PK
        varchar(10) owner_type
        bigint member_id FK, UK
        bigint project_id FK, UK
        bigint balance
    }
    payment {
        bigint payment_id PK
        bigint member_id FK
        varchar(10) type
        bigint amount
        bigint project_id FK
        bigint pledge_id FK, UK
        timestamptz paid_at
    }
    transfer {
        bigint transfer_id PK
        varchar(10) type
        bigint amount
        timestamptz occurred_at
        bigint from_wallet_id FK
        bigint to_wallet_id FK
        bigint payment_id FK, UK
        bigint refund_id FK, UK
        bigint settlement_id FK
    }
    request_key {
        varchar(64) request_key PK
        bigint member_id FK
        varchar(20) action
        varchar(12) status
        varchar(20) result_type
        bigint result_id
        timestamptz created_at
        timestamptz updated_at
        varchar(64) input_hash
        jsonb failure_json
    }
    wallet |o--o{ transfer : "from_wallet_id"
    wallet ||--o{ transfer : "to_wallet_id"
    payment |o--o| transfer : "payment_id"
```

**마감·환불·정산·리워드**

```mermaid
erDiagram
    job {
        bigint job_id PK
        bigint project_id FK
        varchar(10) job_type
        varchar(20) status
        integer target_count
        integer completed_count
        integer failed_count
        timestamptz started_at
        timestamptz ended_at
    }
    refund {
        bigint refund_id PK
        bigint payment_id FK, UK
        bigint amount
        varchar(20) reason
        varchar(10) status
        integer attempt_count
        varchar(500) last_error
        timestamptz completed_at
    }
    settlement {
        bigint settlement_id PK
        bigint project_id FK, UK
        bigint recipient_member_id FK
        bigint gross_amount
        numeric fee_rate
        bigint fee_amount
        bigint net_amount
        varchar(10) status
        timestamptz paid_at
        varchar(500) last_error
    }
    settlement_item {
        bigint settlement_id PK, FK
        bigint payment_id PK, FK, UK
        bigint included_amount
    }
    delivery {
        bigint delivery_id PK
        bigint pledge_id FK
        bigint project_id FK
        bigint min_amount FK
        varchar(10) method
        varchar(500) code_url
        varchar(500) memo
        varchar(12) status
        bigint delivered_by FK
        timestamptz delivered_at
    }
    email_log {
        bigint delivery_id PK, FK
        integer attempt_no PK
        varchar(100) recipient_email
        varchar(200) subject
        text body
        varchar(10) result
        timestamptz sent_at
    }
    reward_batch {
        bigint reward_batch_id PK
        varchar(64) request_key FK, UK
        bigint member_id FK
        bigint project_id FK
        bigint min_amount FK
        integer input_count
        integer assigned
        integer skipped
        integer leftover_codes
        timestamptz completed_at
    }
    settlement ||--o{ settlement_item : "settlement_id"
    delivery ||--o{ email_log : "delivery_id"
```

</details>

전체 DDL은 [마이그레이션 파일](backend/src/main/resources/db/migration)에, 인덱스 실행 계획과 용량 산정은 [물리 설계서](docs/physical-design/physical-design-complete.md)에 있습니다.

## 동시성과 정합성

돈과 선착순 자리를 다루므로, 동시에 요청이 몰리거나 중간에 실패해도 데이터가 어긋나지 않는 것을 목표로 설계했습니다.

### 1. 모든 돈의 이동을 원장에 기록

충전, 후원, 환불, 수수료, 정산은 모두 `LedgerService`를 거칩니다. 지갑 잔액 변경과 `transfer` 원장 기록을 한 트랜잭션으로 처리하며, 원장은 DB 트리거로 수정과 삭제를 막았습니다. 잔액은 언제든 원장 합계와 비교해 검증할 수 있습니다.

### 2. 마지막 자리는 한 명만 확보

정원이 있는 혜택은 남은 자리가 있을 때만 줄이는 조건부 `UPDATE`로 확보합니다. 마지막 자리에 두 명이 동시에 후원하면 한 명만 성공하고, 다른 한 명은 금액 차감 없이 바뀐 혜택을 다시 확인합니다.

### 3. 후원과 마감이 겹쳐도 정확한 판정

후원은 프로젝트를 `FOR SHARE`로, 마감은 `FOR UPDATE`로 잠급니다. 후원끼리는 프로젝트 잠금 때문에 서로 기다리지 않고, 마감은 진행 중인 후원이 끝난 뒤 최종 금액을 계산합니다. 교착 상태를 피하기 위해 여러 테이블을 잠그는 순서도 통일했습니다.

### 4. 같은 요청을 다시 보내도 한 번만 처리

충전, 후원, 취소, 리워드 일괄 지급은 요청마다 고유한 키를 받습니다. 네트워크 오류로 같은 요청을 다시 보내면 새로 처리하지 않고 처음 결과를 돌려줍니다.

### 5. 한 건의 실패가 전체로 번지지 않는 환불

환불은 건마다 별도 트랜잭션으로 처리합니다. 한 건이 실패해도 나머지는 계속 진행하고, 실패 사유를 남겨 관리자가 다시 실행할 수 있습니다.

### 정합성 검사

아래 네 가지를 SQL로 검사합니다. 통합 테스트에서 확인하며, 관리자 화면에서도 실행할 수 있습니다.

| 검사 | 확인하는 내용 |
|---|---|
| IC-1 | 지갑 잔액 = 원장 입금 합계 - 출금 합계 |
| IC-2 | 혜택 정원 = 남은 자리 + 부여된 자리 |
| IC-3 | 프로젝트 보관 잔액 = 유효 후원액 - 정산 완료액 |
| IC-4 | 정산 금액, 수수료, 원장 기록이 서로 일치 |

## 기술 스택

| 구분 | 기술 |
|---|---|
| 프론트엔드 | React 19, TypeScript, Vite, TanStack Query, Tailwind CSS 4 |
| 백엔드 | Java 21, Spring Boot 3.5, Spring JDBC, Spring Security |
| 데이터베이스 | PostgreSQL 16, Flyway |
| 테스트 | JUnit 5, Testcontainers, Vitest, Playwright |
| 배포·CI | Docker Compose, GitHub Actions |

과목 특성에 맞춰 JPA 없이 SQL을 직접 작성했습니다. 프론트엔드 빌드 결과를 Spring Boot jar에 포함해 서버 하나로 실행합니다.

## 실행 방법

**필요한 프로그램**: JDK 21, Node.js 22.12 이상, Docker

터미널 두 개를 저장소 루트에서 열어 실행합니다. Windows에서는 `./gradlew` 대신 `.\gradlew.bat`을 사용하세요.

```bash
# 터미널 1: DB와 백엔드 (http://localhost:8080)
docker compose up -d
cd backend
./gradlew bootRun
```

```bash
# 터미널 2: 프론트엔드 (http://localhost:5173)
cd frontend
npm ci
npm run dev
```

브라우저에서 http://localhost:5173 에 접속합니다.

- **일반 회원**: 회원가입 후 이용
- **관리자**: `admin@dankook.ac.kr` / `admin1234!` (로컬 전용, `ADMIN_EMAIL`과 `ADMIN_PASSWORD` 환경 변수로 변경)
- **API 문서**: http://localhost:8080/swagger-ui.html

예시 프로젝트와 회원이 준비된 상태로 보려면 [시연 실행서](docs/development/demo-runbook.md)를, Docker로 전체를 배포하려면 [배포 안내](docs/development/c-deployment.md)를 참고하세요.

## 테스트

```bash
# backend 디렉터리 (Docker 실행 필요)
./gradlew test

# frontend 디렉터리
npm run lint
npm test
npm run build
```

백엔드 통합 테스트는 Testcontainers로 별도의 PostgreSQL 16을 띄우므로 개발 DB에 영향을 주지 않습니다.
회원가입부터 후원, 정산, 환불 재실행까지 이어지는 17단계 시나리오는 Playwright로 자동화했습니다.

## 프로젝트 구조

```text
dan-launch/
├── backend/     # Spring Boot API
│   └── src/main/java/kr/ac/dankook/launch/
│       ├── member/, team/, project/   # 회원, 팀, 프로젝트와 심사
│       ├── pledge/                    # 혜택, 후원
│       ├── wallet/                    # 지갑, 결제, 원장, 중복 요청 방지
│       ├── settle/                    # 마감, 환불, 정산, 리워드
│       └── common/                    # 공통 인터페이스, 보안, 오류 처리
├── frontend/    # React 화면 (src/features에 기능별로 구성)
├── docs/        # 설계서와 개발 기록
├── ops/         # DB 권한, 백업, 모니터링
└── scripts/     # 빌드 스크립트
```

## 팀원과 역할

기능별로 나누어 각자 DB, API, 화면까지 맡았습니다.

<table>
  <tr>
    <th nowrap>역할</th>
    <th nowrap>이름</th>
    <th nowrap>담당 기능</th>
    <th nowrap>담당 테이블</th>
  </tr>
  <tr>
    <td nowrap align="center">A</td>
    <td nowrap><a href="https://github.com/sewoong02">박세웅</a></td>
    <td>회원, 개발팀, 프로젝트, 심사, 프론트엔드 공통 구조</td>
    <td>member, team, team_member, project, review, notice</td>
  </tr>
  <tr>
    <td nowrap align="center">B</td>
    <td nowrap><a href="https://github.com/donggyu-kang">강동규</a></td>
    <td>혜택, 프로젝트 탐색, 후원과 취소</td>
    <td>benefit, pledge, pledge_benefit</td>
  </tr>
  <tr>
    <td nowrap align="center">C</td>
    <td nowrap><a href="https://github.com/moon4528">문형주</a></td>
    <td>지갑, 결제, 원장, CI와 배포</td>
    <td>wallet, payment, transfer, request_key</td>
  </tr>
  <tr>
    <td nowrap align="center">D</td>
    <td nowrap><a href="https://github.com/uchanni">정유찬</a></td>
    <td>마감, 환불, 정산, 리워드</td>
    <td>job, refund, settlement, settlement_item, delivery, email_log, reward_batch</td>
  </tr>
</table>

## 문서

- 물리 설계서 ([문서](docs/physical-design/physical-design-complete.md) · [PDF](output/pdf/dan-launch-physical-design.pdf)): 테이블, 인덱스, 동시성, 용량 산정
- [응용 설계서 (PDF)](output/pdf/dan-launch-application-design-updated.pdf): 화면, 업무 규칙
- [기술 스택과 공통 개발 표준](docs/단국Launch_00_기술스택선정_공통개발표준.md)
- 역할별 개발 문서: [A](docs/단국Launch_풀스택개발문서_A_회원-개발팀-프로젝트.md) · [B](docs/단국Launch_풀스택개발문서_B_혜택그룹-후원.md) · [C](docs/단국Launch_풀스택개발문서_C_지갑-결제-원장.md) · [D](docs/단국Launch_풀스택개발문서_D_마감-환불-정산-리워드.md)

<details>
<summary><b>협업 규칙</b></summary>

### 브랜치, 커밋, PR

- 브랜치에서 작업하고 PR로 `main`에 합칩니다. 리뷰 승인은 필수가 아니며 본인이 직접 squash merge 할 수 있습니다.
- 브랜치명: `feat/{역할}-{기능ID}-설명` (예: `feat/B-03-pledge`)
- 커밋: `[B-03] 후원 API·확인 화면`
- CODEOWNERS에 따라 담당자가 리뷰어로 자동 지정됩니다. `common/`, `shared/`, `app/`을 바꾸는 PR은 병합 전에 팀 채팅방에 공유합니다.
- CI(백엔드 테스트, 프론트엔드 lint·테스트·빌드)를 통과한 뒤 병합합니다.

### 소유권

- 자기 담당 테이블만 직접 변경합니다. 다른 담당의 테이블은 `common/port` 인터페이스를 통해 변경하며, 조회는 자유롭게 할 수 있습니다.
- 프론트엔드는 자기 `features/*` 폴더만 수정하고, 다른 기능은 `index.ts`에서 공개한 것만 가져옵니다.
- 기술 스택, DDL, API 규약, 포트 인터페이스, 잠금 순서, 라우트, 파일 위치를 바꾸려면 이슈에 "팀 합의 필요"를 남깁니다.

### DB 마이그레이션

| 파일 | 담당 |
|---|---|
| `V1__baseline.sql` | 공통 (수정 금지) |
| `V101__a_*` ~ | A |
| `V201__b_*` ~ | B |
| `V301__c_*` ~ | C |
| `V401__d_*` ~ | D |

이미 병합한 마이그레이션은 고치지 않고 새 파일을 추가합니다.

</details>
