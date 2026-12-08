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
