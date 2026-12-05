# 개별 리워드 지급·수정·재발송 — D-08~D-09

기준: 2026-12-05, main `f600c12`(PR #36 머지), 브랜치 `feat/D-reward-delivery`. D.3.5·D.4의 확정된 개별 변경 계약을 구현했다. A의 실제 TeamAuthorization이 없으므로 정상 권한 통합은 아직 검증하지 않았다. 관련 이슈는 #16, 원고 누적은 #20이며 둘 다 종료하지 않는다.

## API와 상태

접두어: `/api/manage/projects/{projectId}`. 공통 세션 인증·CSRF 및 A `requireProjectMember`를 사용하며 관리자도 해당 팀 권한 검사를 생략하지 않는다.

| API | 입력·결과 |
|---|---|
| POST `/rewards` | `{pledgeId,minAmount,method,codeUrl?,memo?}` → 201 RewardRow. EMAIL은 공백 아닌 코드/링크 필수, DIRECT는 선택. 문자열 최대 500자 |
| PUT `/rewards/{deliveryId}` | `{codeUrl,memo,resend}` → 200 RewardRow. 코드/메모 수정, resend=true이면 같은 트랜잭션에서 EMAIL 재발송 |
| POST `/rewards/{deliveryId}/resend` | 본문 없음 → 200 RewardRow. EMAIL만 가능 |

RewardRow는 원문 필드 `pledgeId,name,email,amount,pledgedAt,minAmount,deliveryId,method,deliveryStatus,codeUrl,memo,deliveredAt,attempts`를 유지한다.

- 프로젝트는 SUCCEEDED 또는 RELEASED, 후원은 PAID, 해당 후원 혜택은 GRANTED여야 한다. 정산 PAID나 출시 완료를 선행 조건으로 추가하지 않았다.
- EMAIL 첫 모의 발송: 기본 `+fail`을 포함한 수신 주소이면 FAILED, 그 외 SENT. 후속 시도는 SUCCESS를 기록하고 delivery를 SENT로 바꾼다. 실제 SMTP나 외부 메일 전송은 없다.
- DIRECT는 DIRECT_DONE이며 email_log를 만들지 않는다. DIRECT 재발송은 수정 동작 이전에 NOT_EMAIL_DELIVERY 409로 거부한다.
- 코드/메모만 수정하면 기존 status·delivered_by·delivered_at·발송 차수는 유지한다. 재발송을 선택하면 새 코드로 로그를 추가하고 담당자·시각·상태를 갱신한다.
- 잘못된 입력 400, 미인증 401, 권한/CSRF 거부 403, 프로젝트 범위 밖 지급 ID·없는 대상 404, 성공 전 지급·중복 지급·DIRECT 재발송 409. A 포트가 없으면 BUSY 503이며 쓰기는 발생하지 않는다.

## 트랜잭션과 잠금

`RewardDeliveryService`의 public 변경 메서드마다 하나의 트랜잭션을 사용한다. 잠금 순서는 다음과 같다.

1. A 권한 확인으로 team ID 조회 → team FOR SHARE → 팀 소속 재확인.
2. 해당 team의 project FOR SHARE → 성공 상태 확인.
3. 해당 프로젝트 pledge FOR UPDATE → pledge_benefit FOR UPDATE → 지급 자격 확인.
4. 수정/재발송은 delivery FOR UPDATE. 최초 지급은 복합 UNIQUE와 `ON CONFLICT ... DO NOTHING`으로 중복이면 ALREADY_DELIVERED 409.
5. delivery 잠금을 유지한 채 `MAX(attempt_no)+1` 계산 → email_log INSERT → delivery 상태/담당자/시각 UPDATE → COMMIT.

팀 잠금 뒤 소속을 다시 확인하되 실제 팀원 제거 API가 공통 team 잠금 규약을 지키는지는 A 구현 후 검증해야 한다. 테스트에서는 ACTIVE/LEFT 멤버십 검사를 제공하는 테스트 전용 A 포트를 사용했다. 운영에 가짜 권한 구현을 넣지 않았다.

발송 결과 계산은 외부 부작용 없는 모의 함수다. 발송 실패 결과는 FAILED 로그와 코드/링크를 함께 커밋한다. 반면 DB 로그 기록 오류는 지급 생성 또는 코드 수정까지 전체 롤백한다. email_log는 기존 UPDATE/DELETE 금지 트리거로 이력을 보존한다. 같은 혜택의 중복 지급 방지와 재발송 요청 자체의 멱등성은 다르다. 명시 재발송 두 건은 각각 한 차수씩 기록하며 요청 재전송을 자동 중복 제거한다고 주장하지 않는다. Q2/Q3 일괄 입력 정책이나 request_key 계약을 변경하지 않았다.

## 검증

실행 명령: backend `bash gradlew test --console=plain`, frontend `npm run build`, `npm run lint`. Java 21·PostgreSQL 16 Testcontainers, 테스트 프로필의 스케줄러 비활성화 환경이다.

전체 백엔드 **110개 통과(실패·오류·스킵 0)**, 신규 테스트 **11개**. 프론트 build/lint도 통과했다. 신규 정상 시나리오는 실제 B 후원·취소, C 충전·원장, D 마감 서비스를 사용하고 프로젝트/팀 메타데이터만 fixture로 준비했다. A 권한만 테스트 대역이다. 각 신규 금융 시나리오 종료 시 IC-1~IC-4가 0행임을 검사한다.

| 신규 검증 | 관찰 결과 |
|---|---|
| EMAIL 생성·불변 이력·정산 독립 | 1개 지급/로그, 코드·수신자·본문 확인, 정산 PENDING에서도 지급, 기존 로그 UPDATE 거부 |
| 모의 실패와 재발송 | FAILED→SENT, attempt 1·2, 실패 시 코드 유지 |
| 수정 후 선택 재발송 | 수정만 하면 시각/차수 보존, 재발송 시 새 코드 로그 추가, 이전 로그 본문 유지 |
| DIRECT | 로그 0건, 재발송/수정과 재발송 거부 시 기존 메모 보존 |
| 동시 최초 지급 | 두 요청 중 한 건만 성공, 나머지 409, 지급/로그 1건 |
| 동시 재발송 | 기존 1차 뒤 두 요청 모두 성공, 차수 1·2·3, 이력 덮어쓰기 없음 |
| 대상·상태 | ONGOING/FAILED 거부, RELEASED 허용, 다른 프로젝트 후원/없는 혜택 거부, 취소 후원/혜택 거부 |
| 로그 INSERT 실패 | 테스트 트리거로 오류 유발, 생성/코드 수정 롤백, 복구 후 1차로 생성 |
| HTTP 계약·권한 | 201/200 응답, 미인증·CSRF·타 팀/비소속 관리자·팀 탈퇴·입력·중복·프로젝트 범위 검사 |
| A 포트 부재 | 세 API 모두 503, delivery/email_log 건수 불변 |

테스트 목록과 합계: [실행 근거](evidence/d-reward-delivery-verification.txt). 현재 쓰기 테스트는 기능·무결성 검증이며 성능 실측이나 실제 사용자 데이터 검증이 아니다. 이전 리워드 설계 SELECT EXPLAIN 수치는 새 변경 API 성능으로 사용하지 않는다.

## 남은 작업

- Q1 성공 전 목록 조회 범위, Q2 일괄 skipped/leftoverCodes, Q3 동일 일괄 요청 재전송 정책 확정.
- 혜택 그룹/후원자 목록, CSV, 일괄 EMAIL/DIRECT, UI-08 및 브라우저 시연.
- 실제 A 권한/팀원 변경 연동, B 내 후원의 지급 상태·코드 조회 연계(D-10). 이 테스트의 코드 DB 보존은 B 화면 조회 검증을 대신하지 않는다.
- demo 서비스 로더·전체 TS-10·C E2E·전체 공간 취합·운영 검증. #16/#20 전체 완료가 아니다.
