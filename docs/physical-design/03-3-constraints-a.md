# 3.3 제약과 업무 규칙 - A

| 규칙 | DB 방어 | 서비스·검증 근거 |
|---|---|---|
| BR-01 이메일 중복 금지 | uq_member_email, ck_member_email_lower | SignupRequest 소문자 정규화, SignupService 중복 필드 오류, 동시 가입 테스트 |
| BR-02 활동 대표 정확히 1명 | ux_team_member_leader는 최대 1명 | 팀 생성과 첫 대표 삽입 동일 TX, TeamService.delegate 팀 잠금, 대표 탈퇴 금지로 최소 1명 유지 |
| BR-03 활동 중 중복 가입 금지 | ux_team_member_active | 팀 잠금 후 ACTIVE 확인, LEFT 이력 보존 후 재가입 |
| BR-04 모집 기간 | ck_project_period | ProjectService.validate의 DB interval '1 year', end>start |
| BR-10 등록비 1회 | C ux_payment_reg_fee, D uq_refund_payment | ReviewService.request 첫 회만 10,000원, revision 재요청 무차감 |
| BR-18 상태별 편집 제한 | 상태·금액·기간 CHECK | ProjectEditPolicy의 상태별 필드 목록, 8개 상태×13필드 회귀 검사 |
| BR-19 대표 전용 동작 | 팀 role/status CHECK | TeamAuthorization 현재 ACTIVE LEADER, team→project 잠금 후 재검사, TS-11 무변경 |
| SIR-03 등록비·반려 환불 | 등록비 UNIQUE, 환불 UNIQUE, 원장 cause 제약 | A 요청과 C 결제/원장 같은 TX, D MANDATORY 반려 환불로 원납부자 반환, 실패 전체 롤백 |

부분 UNIQUE는 DEFERRABLE 제약이 아니다. 대표 위임은 팀 행을 FOR UPDATE로 잡고 기존 대표를 MEMBER로 내린 뒤 새 대표를 LEADER로 올린다. 반대 순서는 잠시 2명이 되어 즉시 인덱스 위반을 만든다. 중간 0명은 같은 트랜잭션 내부 상태이며 실패하면 전체 롤백된다. 모든 팀원 변경이 동일 팀 잠금을 잡아 경쟁 위임/탈퇴와 직렬화된다.

`ck_project_judged`, `ck_project_confirmed_set`은 SUCCEEDED/FAILED/RELEASED와 judged_at/confirmed_amount 존재를 연결하고 `ck_project_released`는 RELEASED와 released_at 존재를 연결한다. 목표액·확정액·수수료 범위도 DB에서 검사한다. `ck_review_decided`는 decision/reviewer_id/decided_at의 동시 NULL을, `ck_review_reason`은 보완·반려의 사유 존재를 보장한다. 빈 문자열 사유는 서버가 추가로 거부한다.

원 요구사항 BR-18의 '종료 후 모두 잠김'과 상세 A 구현 계약의 'SUCCEEDED에서 releaseDueDate만 수정'은 표현 차이가 있다. 이번 구현은 상세 계약 `ProjectEditPolicy`에 맞춰 성공 후 출시 예정일만 허용하며 이 예외를 테스트로 고정했다. 변경 가능한 13개 필드를 비교하고 허용되지 않는 변경은 전체 요청을 거부한다.
