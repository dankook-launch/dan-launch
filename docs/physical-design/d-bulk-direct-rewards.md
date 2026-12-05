# 선택 후원자 외부 지급 완료 — D-09 및 B 내 후원 API 연계

2026-12-05, main `403f363`(PR #37 머지)에서 `feat/D-bulk-direct-rewards` 분기. 기존 개별 지급에 명시 대상의 외부 지급 완료 API를 추가했다. 관련 이슈 #16/#20은 전체 완료가 아니므로 열어둔다.

## 계약·처리 의미

`POST /api/manage/projects/{projectId}/rewards/bulk-direct`

입력: `{minAmount, pledgeIds:[...]}`. 성공: HTTP 200 `{done, skipped}`. `done`은 이번 요청에서 생성한 DIRECT_DONE 수, `skipped`는 선택한 후원 혜택 중 기존 delivery가 있어 보존한 수다. 이메일 SENT/FAILED와 기존 DIRECT_DONE 모두 건너뛰며 코드·메모·담당자·시각·발송 이력을 덮어쓰지 않는다. 새 DIRECT 행의 코드·메모는 null이고 email_log는 생성하지 않는다. 외부 서비스 호출이 아닌 팀의 외부 처리 완료 기록이다.

- 입력 검증: 양의 minAmount, 비어 있지 않은 pledgeIds, 각 ID는 null 아닌 양수. 같은 ID를 두 번 포함하면 INVALID_INPUT 400으로 거부한다. 한 대상이 done/skipped에 중복 집계되지 않도록 입력을 검증한다.
- 세션/CSRF와 A 팀 권한을 검사한다. A 포트 부재는 BUSY 503, 비소속 관리자를 포함한 타 팀 사용자는 403이다.
- SUCCEEDED/RELEASED 프로젝트의 PAID 후원·GRANTED 혜택만 허용한다. 다른 프로젝트/없는 후원·혜택은 404, 성공 전·취소 후원/혜택은 REWARD_NOT_ALLOWED 409다. 한 대상이라도 잘못되면 전체 요청을 거부한다.
- 정산 PAID를 요구하지 않는다. 같은 명시 대상 요청을 다시 보내면 이미 처리된 대상은 skipped로 집계한다. 기존 이메일 발송 실패도 미지급으로 취급해 DIRECT로 바꾸지 않는다.

명시 대상 외부 지급은 Q2/Q3의 ‘미지급자에게 코드를 차례로 배정’하는 API와 구별된다. 같은 요청의 재전송이 다음 미지급자로 이동하지 않는다. request_key·새 action·자동 코드 배정 규칙은 추가하지 않았다. Q1~Q3 결정은 그대로 대기한다.

## 잠금·원자성

team FOR SHARE → 소속 재확인 → project FOR SHARE → **선택한 모든 pledge를 ID 오름차순 FOR UPDATE** → 각 pledge_benefit FOR UPDATE → delivery INSERT 순서다. 입력 순서와 무관하게 같은 잠금 순서를 사용하며, 모든 대상의 자격을 확인한 뒤 쓰기를 시작한다. 개별 지급에서도 같은 pledge→pledge_benefit 순서를 사용한다.

기존 복합 UNIQUE `(pledge_id,project_id,min_amount)` 및 `ON CONFLICT DO NOTHING`으로 같은 혜택은 한 번만 기록한다. 일괄 처리는 한 트랜잭션이며 중간 INSERT 오류는 앞선 새 지급도 롤백한다. 기존 개별 API는 동시 중복 시 409를 반환하고, 이번 일괄 API는 기존 지급을 skipped로 반환한다. 같은 프로젝트의 서로 다른 혜택에도 후원 행 잠금이 적용되므로 잠금 대기가 발생할 수 있다. 처리량·대규모 요청 성능은 측정하지 않았다.

## 검증 범위

PostgreSQL 16 Testcontainers에서 신규 7개 시나리오를 추가하고 기존 A 부재 검증에 bulk-direct를 포함했다.

| 검증 | 확인 내용 |
|---|---|
| 기존 지급 보존·재요청 | 기존 FAILED EMAIL·DIRECT는 보존, 새 1건만 처리; 반복하면 done=0/skipped=3, 이메일 로그 추가 없음 |
| 동시 일괄 요청 | 대상 ID를 정순/역순으로 보내도 두 요청 성공, 총 새 지급 3건·건너뜀 3건 |
| 개별 EMAIL과 경합 | 같은 혜택의 최종 지급 1건, 이메일이 먼저면 기존 로그/코드 보존, 외부 지급이 먼저면 개별 API 409 |
| 잘못된 대상 | 타 프로젝트 후원·없는 혜택·진행 중 프로젝트·취소 후원 거부, 새 지급 없음 |
| 중간 DB 오류 | 두 번째 INSERT 실패 주입 시 첫 INSERT도 롤백, 복구 후 전부 정상 생성 |
| HTTP 계약 | 200 done/skipped, 인증·CSRF·팀 권한, 빈 목록/null/중복/음수/0 입력 거부 |
| 기존 B 내 후원 API | 실패 EMAIL 코드 조회, 수정 코드 반영, 재발송 SENT, DIRECT_DONE·코드 null 확인; 타 회원에게 내역 미노출 |

금융 처리는 실제 B 후원/취소·C 충전/원장·D 마감 서비스이며 테스트마다 IC-1~IC-4를 검사한다. A 권한은 테스트 전용 구현, 팀/프로젝트 메타데이터는 fixture다. 이는 실제 A 권한·팀원 변경 경합의 통합 검증이 아니다.

B의 기존 `GET /api/me/pledges`를 MockMvc로 호출한 결과이며 B 소유 코드는 수정하지 않았다. 실패 발송에서도 코드가 본인에게 반환되는 API 연계는 검증했지만 실제 로그인/브라우저 화면을 끝까지 시연한 결과는 아니다. 전체 TS-10의 코드 일괄 배정도 이번 검증에 포함하지 않는다.

전체 테스트·프론트 build/lint의 실행 합계는 [실행 근거](evidence/d-bulk-direct-verification.txt)를 따른다. 새 스키마·마이그레이션·공통 코드 변경은 없다. 미완료: A 운영 권한, UI-08/브라우저, 목록·그룹·CSV, 일괄 코드 입력 Q1~Q3, demo/전체 E2E, 전체 공간·운영 보고서.
