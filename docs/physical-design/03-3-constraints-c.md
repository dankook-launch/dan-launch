# 3.3 제약 대응 — C

| 요구 | DB 방어 | 서비스·검증 |
|---|---|---|
| BR-09·C-04 음수 잔액 금지 | ck_wallet_balance | 조건부 출금, 0행이면 INSUFFICIENT_BALANCE와 현재 balance |
| C-01 회원당 지갑 한 개 | uq_wallet_member | 가입 트랜잭션에 MANDATORY로 참여, 중복 생성 실패 테스트 |
| 프로젝트 지갑 한 개 | uq_wallet_project | ON CONFLICT(project_id) DO NOTHING 후 기존 ID 조회 |
| 플랫폼 지갑 한 개 | ux_wallet_platform | 초기 V1 플랫폼 행 조회, 없으면 데이터 오류 |
| 결제 대상·충전 한도·등록비 | ck_payment_target, ck_payment_amount, ux_payment_reg_fee | PaymentService 입력 조합 및 한도 검증, 중복 등록비 INVALID_STATE |
| C-03·BR-16 잔액과 원장 일치 | 관련 FK·IC-1 SQL | 동일 트랜잭션, LedgerService만 지갑 잠금·변경 |
| SIR-09 원장 원인·정정 | ck_transfer_cause/direction/charge, uq_transfer_payment/refund, ux_transfer_settlement_type | 이동 전 전체 명령 검증, 반환은 반대 방향 새 REFUND |
| BR-14 원장 불변 | tg_transfer_append_only, fn_forbid_modify | UPDATE/DELETE API 없음, 원장 수정·삭제 거부 테스트와 앱 DB 권한 제한 |
| C-05·SIR-12 1회 처리 | pk_request_key, 상태·action CHECK | INSERT 선점, 회원·action 일치, 기존 결과 replay |
| SIR-10 전역 정합성 | IC-1~4 | 통합 테스트와 측정 데이터에서 모두 0행 |

부족한 잔액·유효하지 않은 이동에서 결제/지갑/원장이 부분적으로 남지 않는지 검사한다. 금액과 원인 조합은 Java에서 의미 있는 업무 오류를 내고 DB가 마지막 방어를 한다. 요청 키 결과의 다형 참조는 DB FK 대신 서비스에서 확인한다.
