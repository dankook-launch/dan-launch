# UI-08 리워드 화면 구현·검증

기준: 2026-12-05, main `6a53075` (#38 → #39 통합 후), `feat/D-reward-ui`.
관련: D-07~D-09, Refs #16, Refs #20. 부분 구현이며 두 이슈는 종료하지 않는다.

## 화면과 API 연결

`frontend/src/features/rewards/pages/RewardsPage.tsx`를 기존 프로젝트 관리 라우트에 연결했다. 기존 공용 레이아웃·컴포넌트·라벨·HTTP 클라이언트를 사용하며 타 feature 내부 구현을 참조하지 않는다.

| 화면 동작 | 기존 API (`/api/manage/projects/{projectId}` 기준) | 처리 |
|---|---|---|
| 혜택 그룹·미지급 집계 | GET /rewards/groups | 첫 그룹 기본 선택, `rewardEnabled`로 변경 기능 분리 |
| 후원자·지급 상태 필터 | GET /rewards?minAmount=&filter= | 전체/미지급/SENT/FAILED/DIRECT_DONE, 서버 정렬 사용 |
| 개별 코드·링크 입력/발송 또는 외부 지급 | POST /rewards | EMAIL 코드 필수, DIRECT는 확인 후 완료 |
| 코드·메모 수정 | PUT /rewards/{deliveryId} | 각각 최대 500자, EMAIL만 선택 재발송, 기본 false |
| 실패 재발송 | POST /rewards/{deliveryId}/resend | FAILED EMAIL만 버튼 제공, 확인 후 실행 |
| 선택 외부 지급 | POST /rewards/bulk-direct | 현재 목록의 미지급 ID만 선택, done/skipped 결과 표시 |
| CSV 내려받기 | GET /rewards.csv?minAmount= | 상태 필터와 무관한 그룹 전체임을 안내, Blob 다운로드/오류 표시 |

최초 코드 입력은 원문 인라인 입력 대신 수정과 동일한 모달로 구성했다. 데이터·API 계약은 같다. `reward-tab-{minAmount}`, `reward-csv`, `reward-resend-{deliveryId}` testid를 유지하며 행/선택 외부 지급 testid를 추가했다. Q3와 연결되는 코드 자동 일괄 배정은 화면·API 모두 이번 범위가 아니다.

## 상태와 예외

- ONGOING은 목록·CSV 읽기 전용이다. 성공 이후 권한은 서버의 `rewardEnabled`를 따르며 정산 지급 완료 여부를 별도 조건으로 추가하지 않는다. 빈 그룹에는 대상 없음과 펀딩 결과 링크를 표시한다.
- 그룹/필터/프로젝트 변경 시 선택과 편집 상태를 초기화한다. 이미 지급된 대상은 선택할 수 없으며 FAILED EMAIL도 기존 지급으로 취급한다.
- 변경 중 버튼을 막고 자동 재전송하지 않는다. 성공뿐 아니라 오류 후에도 그룹/목록을 다시 조회해 중복 처리·오래된 화면을 줄인다. 최종 권한·중복 판정은 기존 서버 API가 수행한다.
- 조회 실패 시 캐시에 남은 후원자·코드를 화면에서 숨긴다. 코드/링크는 평문으로 표시하여 임의 URL을 실행하지 않는다. CSV 오류도 표시하며 오류 Blob을 CSV로 저장하지 않는다.
- 실제 SMTP 연결은 없다. 기존 서버의 `email_log` 모의 결과만 사용한다.

## 검증과 근거 구분

| 구분 | 결과 | 확인 범위 |
|---|---|---|
| 백엔드 PostgreSQL 포함 전체 회귀 | 125 통과, 실패·오류·스킵 0 | 기존 API 회귀; 정상 A 권한은 기존 테스트 대역 |
| 프론트 build / lint | 통과 | TypeScript·번들·정적 검사 |
| Chromium 계약 응답 | 6 통과 | 그룹/필터/선택 초기화, 개별 입력/수정/재발송, 선택 DIRECT, CSV, 읽기 전용/빈 대상, 오류/개인정보 숨김 |
| 실제 서버·PostgreSQL·로그인 | 1 통과 | A 포트 부재 시 503, 재조회 및 후원자 표/CSV 미노출 |
| PC 화면 확인 | 1440×1000 | 계약 화면·읽기 전용·실제 접근 차단의 화면 확인 |

초기 계약 실행은 테스트 경로 가로채기 오류 및 완료 상태 대기 오류로 실패했다. 수정 후 최종 6개 모두 통과했다. 실제 API 테스트의 첫 캡처는 재조회 로딩을 담아 오류 표시까지 기다리도록 보완하여 다시 실행했다. [실행 기록](evidence/d-reward-ui-verification.txt).

정상 리워드 화면은 Playwright가 API 응답을 가로챈 계약 검증이며 실제 A 정상 로그인/팀 권한/지급 E2E 결과가 아니다. 실제 서버 검증에는 가짜 A 운영 구현이나 후원 데이터 직접 INSERT를 추가하지 않았다. 격리 DB에는 기본 관리자만 생성했다. 테스트 서버·DB는 종료했다.

## 재실행

프론트 의존성과 Playwright Chromium을 준비한다. 브라우저 설치 경로는 실행 환경에 맞게 지정한다. 아래 명령은 frontend 디렉터리 기준이다. 계약 테스트는 개발 서버 또는 프론트가 포함된 서버에 대해 실행할 수 있다.

```sh
D_E2E_BASE_URL=http://127.0.0.1:15173 npx playwright test --config src/features/rewards/playwright.config.ts rewards.contract.e2e.ts
```

실제 API 차단 검증은 현재 A 구현을 포함한 backend와 별도 테스트 PostgreSQL 16을 먼저 실행한다. 기본 관리자 또는 `E2E_ADMIN_EMAIL`, `E2E_ADMIN_PASSWORD`로 계정을 지정한다. `rewards.live.e2e.ts`는 공통 E2E의 실제 회원/팀/프로젝트 생성과 외부 회원·탈퇴 팀원·비소속 관리자 403 검증을 재사용한다. API와 브라우저는 모두 아래 D 설정의 baseURL을 사용한다.

```sh
D_E2E_BASE_URL=http://127.0.0.1:18173 npx playwright test --config src/features/rewards/playwright.config.ts rewards.live.e2e.ts
```

`D_E2E_OUTPUT_DIR`로 결과/스크린샷 경로를 지정할 수 있다. 기본은 `/tmp/dan-launch-reward-ui-results`다. 변경은 D feature 안에만 두었고 공통 빌드·CI를 수정하지 않았으므로 위 Playwright 실행은 별도 명령이다.

## 화면 근거

아래 두 정상 화면의 데이터는 계약 테스트 fixture다. 실제 후원자의 정보가 아니다.

![계약 응답 기반 리워드 관리](evidence/d-reward-ui-contract.png)

![계약 응답 기반 진행 중 읽기 전용](evidence/d-reward-ui-readonly-contract.png)

다음은 2026-12-05 당시 실제 로그인/서버가 반환한 A 포트 부재 오류의 과거 기록이다. 현재 테스트의 기대 결과는 403이다.

![실제 서버 A 부재 접근 차단](evidence/d-reward-ui-unavailable-live.png)

## 남은 범위

A TeamAuthorization과 공개 관리 프레임/헤더는 최신 main에 구현됐다. 정상 지급·재발송·CSV와 B 내 후원 코드 표시의 실제 브라우저 검증은 `a-pr40-review.md`에 기록돼 있다. 동시 팀원 변경 경합, Q3 C/D 계약 확정과 코드 자동 일괄 배정, 전체 TS-10·demo·시연은 별도다. #16/#20 전체 완료로 표시하지 않는다.

## 2026-12-08 A 연동 테스트 수정

PR #40 head `587953f`에 main `b7a4626`을 통합했다. 계약 테스트에 A 관리 프레임의 ProjectManage 응답을 추가했고, 실제 서버 파일은 고정 프로젝트/A 부재 503 전제를 제거했다. D 전용 설정으로 계약 6개·실제 권한 3개, 합계 9/9 통과(34.2초). frontend build/lint 및 단위 테스트 9개도 통과했다. 위 2026-12-05 검증 표와 화면은 당시 기록이며 이번 결과와 구분한다. 기본 CI는 별도 Playwright 명령을 실행하지 않는다.
