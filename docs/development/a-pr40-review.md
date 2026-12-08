# PR #40 A 연동 리뷰

2026-12-08. 최신 main `ddf4d6c`에 D head `587953f95956f97e4e553afabf863bb9fb106abc`를 적용한 독립 checkout에서 검증했다. D 원격 브랜치나 PR 본문을 변경하지 않았다.

## 발견 사항

### P2: 계약 테스트가 A 프로젝트 조회를 처리하지 못함

`rewards.contract.e2e.ts`의 setup은 /auth/me·/me/wallet·rewards 경로만 처리한다. main의 app/router는 리워드 화면을 ProjectManageFrame으로 감싸 `/api/manage/projects/12`를 먼저 조회한다. 첫 테스트를 실제 실행하자 `Unexpected API: GET /api/manage/projects/12`로 실패했다. 이는 실제 지급 API 결함이 아니라 A 라우터 통합 후 오래된 계약 fixture 문제다.

최대 실패 1로 실행한 원본 결과: 1 failed, 5 did not run. 독립 checkout에 A ProjectManage 응답 fixture만 추가한 후 동일 6개 테스트가 모두 통과했다(19.5초). 적용 가능한 수정안은 [pr40-a-contract-fixture.patch](evidence/pr40-a-contract-fixture.patch)다. 이 패치는 PR #40 파일을 대상으로 하며 main의 D 기능을 새로 구현하는 패치가 아니다.

### P2: 실제 서버 테스트의 A 부재 503 가정이 더 이상 성립하지 않음

`rewards.live.e2e.ts`는 관리자 로그인 후 고정 projectId=1의 rewards/groups가 503이라고 가정한다. 현재 main에는 실제 A TeamAuthorization이 있고 ProjectManageFrame이 먼저 프로젝트 권한을 검사한다. 존재하지 않는 프로젝트면 404, 비소속 관리자면 403이며 rewards/groups 요청 자체가 발생하지 않을 수 있다. 현재 정상 애플리케이션에서 A 부재를 재현하려고 하면 안 된다.

실제 A API로 회원·팀·프로젝트를 생성한 뒤 외부 회원/관리자의 403·후원자/CSV 미노출을 검사하도록 바꾸고, 성공 경로는 `e2e/project-lifecycle.spec.ts`의 `A_VALIDATE_D_PR40=1` 검증을 연결하는 것을 요청한다. 서비스 부재 503은 이미 있는 전용 백엔드 outage 테스트의 범위다. 이번 live 파일은 정적 검토했으며 실행 결과로 표시하지 않는다.

## 검증 범위

| 확인 | 결과 |
|---|---|
| 최신 main + PR #40 적용 | 충돌 없음 |
| 기존 계약 테스트 | 첫 테스트 실패 재현, 나머지 5개 미실행 |
| A fixture 추가 후 계약 테스트 | 6/6 통과 |
| 프론트 build/lint | 통과 |
| 실제 정상 지급·재발송·CSV·A 헤더 | 이전 #13의 동일 D head 격리 checkout 검증 통과를 참조. 이번 실행은 계약 테스트 재검증 |
| Q3 코드 자동 일괄 배정 | PR #40 범위 밖, 협의/구현 미완료 |

재현: 독립 checkout에 main을 두고 `git cherry-pick --no-commit 587953f` 적용, npm ci, Vite 기동. Playwright testDir을 `src/features/rewards`, testMatch를 `*.e2e.ts`로 지정해 `rewards.contract.e2e.ts` 실행. 기본 프로젝트 설정은 e2e/만 대상으로 하므로 명시적 별도 설정이 필요하다. 최초 재현에서는 `--max-failures 1`, 패치 후에는 제한 없이 실행했다.

## A 의존성 인계

- PR #40 본문의 A 구현 부재, 공개 export·헤더 연결 대기는 #41~43으로 해소됐다. 해당 설명은 현재 코드와 다르다.
- C PR #29의 A 가입·팀·프로젝트·심사 부재 설명도 과거 상태다. C 준비 검사는 #13에서 통과했다. C 전체 17단계 자동화는 별개로 남는다.
- Q3는 [A 계약 검토안](a-q3-contract-review.md)에 입력 바인딩·실패 경합·권한·보관과 C/D 확인 항목을 구체화했다. A 검토가 C/D 합의 완료를 뜻하지 않는다.
- 이번 리뷰로 D PR을 대신 병합하거나 D/C 이슈 전체를 종료하지 않는다.

## 후속: 실제 권한 거부 E2E 구현 (2026-12-08)

`frontend/e2e/reward-access.spec.ts`에 실제 API로 회원·팀·초안 프로젝트를 준비하는 테스트를 추가했다. 외부 회원, 탈퇴한 팀원, 비소속 관리자 각각에 대해 아래를 검사한다. 고정 프로젝트 ID나 API mock을 사용하지 않는다.

- 소유자의 관리 조회·리워드 그룹·목록·CSV는 200. 탈퇴 시나리오는 해당 팀원도 탈퇴 전 네 조회가 200임을 확인한다.
- 비소속/탈퇴 후 같은 네 API는 403/FORBIDDEN이며 CSV 다운로드 헤더와 비공개 프로젝트명을 반환하지 않는다.
- 실제 브라우저는 A 관리 프레임의 403을 표시한다. 재시도도 403이며 프로젝트 제목·후원자 표·CSV 버튼을 노출하지 않고 D 리워드 조회를 시작하지 않는다.

검증 결과: main `231b64d` 기반에서 3/3 통과. 별도 checkout의 main `ddf4d6c` + D `587953f` 조합에서도 동일 테스트 3/3 통과했다. 이 두 main 사이의 #45는 문서만 변경했다. 같은 D 조합에서 `A_VALIDATE_D_PR40=1`의 실제 정산·출시·코드 입력·수정/재발송·CSV·후원자 코드 표시·IC-1~4 0건 흐름도 다시 통과했다(합계 4/4, lifecycle 50.2초). frontend build/lint 및 단위 테스트 9개 통과.

실행: 별도 E2E DB로 backend와 frontend를 기동하고 frontend에서 다음을 실행한다. 기본 CI는 이 브라우저 테스트를 실행하지 않으므로 로컬 실행 결과와 CI 결과를 구분한다.

```sh
npx playwright test e2e/reward-access.spec.ts --output=test-results/access
# D PR #40을 적용한 격리 checkout에서만 추가 성공 흐름 실행
A_VALIDATE_D_PR40=1 npx playwright test e2e/reward-access.spec.ts e2e/project-lifecycle.spec.ts --output=test-results/access-d
```

기본 URL은 `http://localhost:5173`, 별도 포트는 `E2E_BASE_URL`로 지정한다. lifecycle의 실제 마감 대기는 개발 서버 `APP_SCHEDULER_DELAY_MS=1000`을 사용했다. 관리자 로그인은 기존 `E2E_ADMIN_EMAIL`/`E2E_ADMIN_PASSWORD` 설정을 따른다. 초기 실행에서 fixture의 필수 videoUrl 누락으로 3건이 실패했고 유효 URL을 넣은 최종 실행은 모두 통과했다.

이 테스트는 빈 초안에 대한 최초 접근 차단과 실제 권한 회수를 검사한다. 이미 렌더링된 후원자 개인정보의 캐시 제거·동시 탈퇴 경합을 검증했다고 주장하지 않는다. D의 기존 `rewards.live.e2e.ts`는 여전히 오래된 503 가정이므로 D에서 제거/교체해야 한다. 새 권한 테스트와 기존 lifecycle 성공 흐름을 재사용할 수 있으며, 기존 계약 fixture 수정 패치도 여전히 필요하다. Q3 계약 확인 및 운영 구현은 별도 대기다.

## 후속: D 브랜치 대상 실제 수정

`test/A-pr40-test-integration`에서 D `587953f`에 main `b7a4626`을 통합하고 문서 충돌을 양쪽 기록 보존으로 해결했다. 계약 fixture를 실제 소스에 반영하고, `rewards.live.e2e.ts`는 기존 503 코드를 제거해 A의 실제 권한 테스트를 import하도록 교체했다. 테스트 내부의 환경변수 URL을 Playwright baseURL fixture로 바꿔 D 전용 설정과 기본 A 설정 모두에서 API와 브라우저가 같은 서버를 사용한다.

D 전용 Playwright 설정으로 계약 6개·실제 서버 권한 3개 합계 9개 통과, build/lint 및 단위 테스트 9개 통과. 변경 PR의 base는 `feat/D-reward-ui`다. 최신 main 통합으로 변경 목록에 이미 main에 병합된 A 작업들이 포함되며, 새 테스트 수정과 구분해야 한다. 이 수정 PR을 적용해도 PR #40 자체는 main 병합 대기로 남는다. Q3에 대한 C/D 답변이나 합의는 추가되지 않았다.

기본 A 설정에서도 `E2E_BASE_URL=http://127.0.0.1:5175 A_VALIDATE_D_PR40=1`로 권한 3개 + lifecycle 1개가 통과했다. lifecycle 49.8초, 전체 1.0분이며 실제 정산·출시·리워드 입력/재발송·CSV·B 코드 표시·IC-1~4 0건을 확인했다.
