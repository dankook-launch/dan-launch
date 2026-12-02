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

```bash
# 1. 개발 DB (PostgreSQL 16)
docker compose up -d

# 2. 백엔드 (http://localhost:8080, API 문서 /swagger-ui.html)
cd backend
./gradlew bootRun

# 3. 프론트엔드 (http://localhost:5173, /api 는 8080으로 프록시)
cd frontend
npm install
npm run dev
```

배포: `docker compose -f docker-compose.prod.yml up -d --build` → `http://서버:8080` 하나로 프론트·API 동작.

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
