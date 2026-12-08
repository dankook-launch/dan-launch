# D 팀 펀딩 결과·정산 조회

2026-12-04 검증. 최신 main `7998d11`, 선행 정산 PR #32의 `c1cacba`에서 작업했다. A #5는 OPEN이며 TeamAuthorization 운영 구현과 project-manage 공개 export는 아직 없다.

## 조회 계약과 권한

GET `/api/manage/projects/{projectId}/settlement`는 원문 D.4의 SettlementView를 반환한다. 서버에서 로그인 사용자 ID를 받아 A `requireProjectMember(memberId, projectId)`로 권한을 검사하고 `roleInProject`로 isLeader를 결정한다. 관리자라는 이유로 팀원 검사를 우회하지 않는다. A 포트가 없으면 공통 BUSY 503을 반환하며 금융 데이터를 조회/반환하지 않는다. 존재하지 않는 프로젝트는 A 계약 및 최종 프로젝트 조회에서 404로 처리한다.

| 필드 | 조회/표현 |
|---|---|
| 프로젝트 | projectId, status, goalAmount, confirmedAmount, judgedAt, isLeader, releasedAt, releaseUrl |
| settlement | settlementId, grossAmount, feeRate, feeAmount, netAmount, status, paidAt, recipientName, lastError. 미생성 시 null |
| refundProgress | FAILED일 때만 total/done/pending/failed. 대상 없으면 각 0, 다른 프로젝트 상태에서는 null |
| jobs | 해당 project_id의 jobType/status/startedAt/endedAt, 최신순 |

readOnly 트랜잭션이며 금액 이동·상태 수정 SQL이 없다. 판정 전 confirmedAmount=null과 실패 후 0원을 구분한다. recipientName은 지급 완료에 기록된 수령인에서 읽는다. 현재 대표로 기존 수령인을 바꾸지 않는다.

환불은 refund → payment → pledge 조인으로 프로젝트를 제한하고 FUNDING_FAILED만 집계한다. pledge.status='PAID' 조건을 넣지 않아 이미 REFUNDED로 바뀐 완료 후원을 놓치지 않는다. 진행 중 취소(CANCEL)와 등록비 반환(REVIEW_REJECTED)은 결과 집계에서 제외된다. 개인별 후원자 명단이나 관리자 전체 운영 내역을 반환하지 않는다.

기존 프로젝트/정산 FK·정산 project_id UNIQUE·refund payment_id UNIQUE·job(project_id,started_at) 인덱스를 사용한다. V1/기존 마이그레이션은 수정하지 않았다. 이 조회의 대규모 EXPLAIN/지연 측정은 아직 하지 않았다.

## 화면과 A 연결 범위

- `/manage/projects/:projectId/settlement`의 준비 화면을 실제 Query/조회 화면으로 교체했다. Query 키는 A 출시 mutation의 무효화 계약과 동일한 `['settlement', projectId]`다.
- 목표/확정 후원액/달성률/모집 결과, 판정 전 및 반려 안내, 정산 대기·완료·실패, 수수료 산식·수령인·지급일시, 목표 미달 환불 진행, 작업 이력, 새로고침을 제공한다.
- `settlement-net`에 대표 지급액을 표시한다. 환불 진행률은 0건에서 나누지 않으며 실패 환불은 관리자 확인 안내를 표시한다. 기술적인 lastError 원문은 팀 화면에 출력하지 않는다.
- 이미 등록된 출시 정보는 정산 완료와 독립적으로 표시한다. 외부 링크는 http/https만 열며 새 창에 noopener/noreferrer를 적용한다.
- **A의 ProjectManageHeader/useProjectManage/useReleaseMutation은 미제공이다.** 일반 페이지 제목을 사용하고 프로젝트명·팀명·마감시각 헤더, 출시 등록 동작은 구현 완료로 표시하지 않는다. D가 A 공개 기능을 복제하거나 가짜 운영 포트로 권한을 통과시키지 않는다.

## 검증 근거와 한계

백엔드 전체 **95개, 실패/스킵 0**. 새 조회 테스트 5개 + A 부재 차단 1개를 추가했다. 실제 PostgreSQL 16과 B 후원/취소·C 충전/결제/원장·D 마감/환불/정산을 사용한다. A의 권한·대표 조회만 테스트 전용 대역이다.

- 판정 전 null/빈 목록, 180,000원 성공 정산의 6% 수수료 10,800원·대표 지급 169,200원, 수령인·일시·프로젝트별 이력 확인.
- 완료/대기/실패 환불 1/1/1 집계 → 실제 재실행 후 3/0/0. 취소 및 등록비는 제외하고 완료 후원도 집계.
- 후원 0건 실패의 확정액 0/환불 0건, 정산 PENDING 상태에서도 RELEASED 정보 조회 및 선택 링크 null 확인.
- 비로그인 401, 다른 팀원·비소속 관리자·탈퇴 팀원 403, 없는 프로젝트 404, A 부재 503 및 금융 필드 미노출 확인. 새 금융 테스트 후 IC-1~4 모두 0행.
- 프론트 build/lint, 실행 jar 빌드 통과. 기존 zod 주석 경고 외 실패 없음.

Chromium **6개 통과**를 다음처럼 구분한다.

| 종류 | 수 | 검증 범위 |
|---|---:|---|
| 화면 계약 | 5 | 명세에 맞춘 HTTP 테스트 응답으로 성공 금액/이력, 환불 진행/새로고침/0건, 판정 전/반려/지급 실패/출시 링크, 접근 거부·재조회, 잘못된 ID API 미호출 |
| 실제 API | 1 | 독립 PostgreSQL+일반 실행 jar에서 관리자 로그인 → 팀 조회 BUSY 503 → 금액 미노출 → 재시도 503. 응답 대체 없음 |

정상 화면 캡처는 **계약 테스트 화면**이며 실제 A 연동 증거가 아니다. 실제 A 팀원/대표 권한·프로젝트 헤더/마감시각·출시 등록과 정상 조회 브라우저 통합, 전체 시연은 미검증이다. 테스트 앱/DB는 검증 후 정리한다.

재현: 실행 중인 별도 앱의 `D_E2E_BASE_URL`을 지정하고 frontend에서 `playwright test --config src/features/settlement/playwright.config.ts` 실행. `*.contract.e2e.ts`는 화면 계약, `*.live.e2e.ts`는 A 포트 부재를 전제로 하는 실제 API 검사다. A 구현 도입 후 live 시나리오와 부재 테스트 컨텍스트를 갱신해야 한다.

원문 결과: [d-team-settlement-verification.txt](evidence/d-team-settlement-verification.txt).

![계약 테스트: 지급 완료](evidence/d-team-settlement-paid-contract.png)

![계약 테스트: 환불 진행](evidence/d-team-refund-progress-contract.png)

![실제 API: 권한 포트 부재 차단](evidence/d-team-settlement-unavailable-live.png)
