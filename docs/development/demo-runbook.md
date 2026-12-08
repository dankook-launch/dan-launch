# 실제 서비스 기반 demo 및 17단계 실행

일반 프로필에는 demo 데이터 로더와 실패 주입 Bean이 등록되지 않는다. 시연은 기존 데이터가 없는 별도 PostgreSQL DB에서 명시적으로 `demo` 프로필을 사용한다. 로더는 관리자 1명만 있는 경우에만 동작하며 기존 DB를 삭제하거나 초기화하지 않는다.

## 준비와 실행

Java 21, Node 22, PostgreSQL 16, 프론트 의존성과 Playwright Chromium을 준비한다. DB 생성은 운영 DB와 다른 이름으로 수행한다. 아래 값은 전용 DB 예시이며 사용 중인 DB 주소를 그대로 덮어쓰지 않는다.

```powershell
# 새로 생성한 전용 DB를 가리킨다. 기본 관리자 환경값은 application.yml 참조.
$env:SPRING_DATASOURCE_URL='jdbc:postgresql://localhost:5432/launch_demo_fresh'
$env:SPRING_PROFILES_ACTIVE='demo'
$env:APP_SCHEDULER_DELAY_MS='1000'
cd backend
.\gradlew.bat bootRun
```

로그의 `Demo seed completed` 이후 바로 별도 터미널에서 실행한다. P3/P4는 로더 실행 시각부터 약 3/4분 후 마감되므로 시작을 오래 미루면 새 전용 DB로 다시 준비한다. 테스트는 재시도를 자동 수행하지 않는다. 실패한 DB는 진단용으로 보존한다.

```powershell
cd frontend
# Vite를 쓴다면 npm run dev로 실행한 주소. /api는 백엔드 8080으로 프록시된다.
$env:E2E_BASE_URL='http://localhost:5173'
npx playwright test --config playwright.demo.config.ts
```

프론트 빌드 결과를 포함한 단일 서버는 E2E_BASE_URL을 그 서버 주소로 지정한다. 관리자 기본값을 바꿨다면 `E2E_ADMIN_EMAIL`/`E2E_ADMIN_PASSWORD`도 동일하게 지정한다. 일반 `playwright.config.ts`는 fresh demo DB가 필요한 이 테스트를 제외하며 전용 설정이 1~17단계 테스트를 실행한다. 전용 설정을 쓰지 않은 일반 테스트 성공으로 전체 시연 완료를 주장하지 않는다.

## 시연 계정과 데이터

모든 일반 시연 계정 비밀번호는 `demo1234!`이며 최초 충전은 각각 300,000원이다. 이후 등록비·후원에 따른 잔액은 실제 원장으로 차감된다.

| 계정 | 역할 |
|---|---|
| s1@dankook.ac.kr | DEMO 팀 1 대표, P1~P5 |
| s2@dankook.ac.kr | DEMO 팀 1 팀원, 신규 팀 대표 위임/되돌리기 |
| s3@dankook.ac.kr | DEMO 팀 2 대표, DRAFT/IN_REVIEW/보완 이력 |
| s4@dankook.ac.kr | DEMO 팀 2 팀원, 탐색·후원·취소 |
| s5@dankook.ac.kr, s6@dankook.ac.kr | P3/P4에 각 60,000원 후원 |
| s7+rf@dankook.ac.kr | P4 후원자, 목표 미달 환불 첫 시도 실패 |
| s8+fail@dankook.ac.kr | P3 후원자, 리워드 첫 모의 이메일 실패 |

P1은 누적형 3,000/10,000/20,000(정원 10), P2는 택1형, P3는 목표 150,000·후원 180,000·3분 마감, P4는 목표 1,000,000·후원 180,000·4분 마감, P5는 최상위 혜택 정원 1이다. P1/P2/P5는 7일 후 마감한다. 팀 2에는 DRAFT·IN_REVIEW·보완 요청 이력의 프로젝트가 있다. 생성 ID는 로그 및 실제 팀 프로젝트 조회 API로 확인하며 고정 ID를 가정하지 않는다.

## 재실행·장애 경계

로더는 A Signup/Team/Project/Review/Start, B Benefit/Pledge, C Charge 서비스를 사용하며 직접 업무 INSERT를 하지 않는다. PostgreSQL 세션 advisory lock으로 동시에 두 로더가 실행되는 것을 직렬화한다. 각 업무 서비스의 트랜잭션을 유지하므로 초기화 전체가 하나의 원자적 트랜잭션은 아니다. 도중 실패하면 앱 시작이 실패하며 부분 DB를 자동 복구·삭제하지 않는다. 로그를 확인하고 별도의 새 DB에서 재시도한다. 관리자 외 회원이 있으면 재기동 시 seed를 건너뛰고 기존 데이터를 보존한다.

DemoFaultInjector는 FUNDING_FAILED 환불에 한해 원결제 회원 이메일의 `+rf`와 DB의 attempt_count=0을 확인해 금전 이동 전에 실패시킨다. 실패 이력이 별도 트랜잭션에서 저장된 뒤 관리자 재실행은 통과한다. 프로세스 메모리 카운터를 사용하지 않는다. 이미 완료된 환불의 재실행은 기존 API가 409로 거부한다. 실제 SMTP는 사용하지 않는다.

## 검증 근거

2026-12-08 실제 단일 서버(`127.0.0.1:8080`, Spring Boot가 프론트 정적 파일 제공), 새 전용 DB에서 17단계 연속 시연 **1건 통과 / 실패·스킵 0**, 242.3초. 업무 API 대역이나 브라우저 테스트 중 SQL 상태 조작 없이 실행했다. 15단계는 재시도 버튼 비활성화만으로 완료를 판단하지 않고 실제 POST 성공 응답을 기다린 뒤 잔액 +60,000원·중복 409·전체 환불 DONE을 검증한다. 재현 가능한 설정과 테스트는 이번 PR에 포함되며 원시 실행 요약은 `../physical-design/evidence/demo-verification.json`이다.

`DemoIntegrationTest`는 독립 PostgreSQL에서 서비스 기반 seed, 기존 DB 재실행 무변경, 3건 중 1건 실패/2건 반환, 관리자 재실행 후 총 반환 3건, 중복 재실행과 IC-1~IC-4를 검증한다. `DemoProfileTest`는 일반 프로필/명시 demo 프로필의 주입 Bean을 구분한다. 실제 브라우저의 최종 결과는 PR과 evidence 실행 기록에 기재한다.
