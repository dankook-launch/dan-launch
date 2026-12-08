# 3.3 일반 제약조건 설계 — D

DB 제약과 여러 행·테이블을 확인하는 서비스 규칙을 구분한다. 전체 DDL은 [3.1](03-1-base-d.md), 실제 구현 검증은 [기존 환불](d-phase2-refunds.md)·[정산 근거](d-settlement-integrity.md)에 있다.

| 규칙 | DB 구현 | 서비스·검증 경계 | 상태 |
|---|---|---|---|
| BR-11 원결제 전액 반환·중복 방지 | uq_refund_payment, amount>0, fk_refund_payment; C uq_transfer_refund | RefundServiceImpl/RefundBatchWorker가 사유·결제 유형·원납부자·금액 대조. CHECK만으로 원결제 금액 일치를 보장하지 않음 | 실제 C 원장·B 취소 연동 검증, A 반려 연동 대기 |
| BR-12 정산 산식·중복 방지 | uq_settlement_project, ck_settlement_amounts, pk_settlement_item, uq_settlement_item_payment; C ux_transfer_settlement_type | 확정액·상세 합·결제 귀속·PAID 상태·보관 잔액 검사 후 FEE/PAYOUT 원자 처리 | 실제 B/C/D 검증, 대표 조회는 테스트 대역 |
| BR-13 후원 혜택별 지급 1건 | uq_delivery_pledge_benefit, pledge_benefit을 참조하는 복합 FK | 팀 권한·SUCCEEDED/RELEASED·PAID·GRANTED 검사, 최초 지급 ON CONFLICT 중복 거부 | 개별 지급/수정/재발송 구현·동시 지급 1건 검증. 실제 A와 일괄 지급은 대기 |
| BR-15 발송 이력 보존 | email_log 복합 PK(delivery_id,attempt_no), FK, UPDATE/DELETE 금지 트리거 | delivery 잠금 안에서 다음 차수 계산, 로그와 지급 변경을 같은 트랜잭션으로 기록 | 모의 실패/재발송·동시 차수·불변 로그·DB 오류 롤백 검증 |
| BR-17 보관금 대조 | 잔액 음수 CHECK는 C wallet, 정산 양수·산식 CHECK | 마감 시 유효 후원액=보관 잔액, 지급 후 보관 잔액=0; IC-3/4로 교차 대조 | 구현·기존 금융 테스트 검증 |
| 상태·완료시각 | ck_refund_done, ck_settlement_paid, ck_job_ended | 서비스가 완료/실패 변경을 잠금과 같은 트랜잭션으로 처리 | 구현 |
| 상태·횟수·건수 | reason/status 열거 CHECK, attempt_count>=0, job completed+failed<=target | 실패 이유 500자 제한·이미 완료된 결과 덮어쓰기 금지 | 구현 |

## 무결성 요구(SIR) 대응

| ID | 역할 문서에서 확인되는 연결 | 구현·한계 |
|---|---|---|
| SIR-04 | D.3.2 마감 판정 | 프로젝트 잠금·확정 금액·상태·후속 대상 생성·성공 job 원자 처리; 실패 job은 롤백 뒤 별도 기록 |
| SIR-05 | D.3.3 환불 실행 | 건별 환불·원장·잔액·후원 상태 원자 처리; MANDATORY worker와 외부 TransactionTemplate 경계 |
| SIR-06 | D.3.4 정산 지급 | team→project→settlement→wallet 잠금, moveAll FEE/PAYOUT 및 PAID 기록 원자 처리 |
| SIR-08 | D.9에서 대응 대상으로 명시 | 저장소 역할 문서에는 번호별 원문 정의가 없어 최종 요구사항 원문의 문구 대조가 필요. 리워드 관련 DDL만으로 이 번호의 충족을 확정하지 않음 |

이번 물리 측정은 합성 데이터를 직접 INSERT하며 DB 선언 제약만 적용한다. 금융 원장·권한·업무 무결성의 새로운 통과 근거로 사용하지 않는다. 기존 검증과 미구현 정책 Q1~Q3는 [실행계획](../development/d-execution-plan.md)에 구분한다.

개별 리워드 쓰기는 물리 SELECT 측정과 별도로 [PostgreSQL 통합 테스트](d-reward-delivery.md)에서 검증했다. 테스트 전용 A 권한이며 실제 팀 권한/화면 연결은 남아 있다.

후속 [선택 외부 지급](d-bulk-direct-rewards.md)도 BR-13 복합 UNIQUE를 사용해 기존 지급을 보존한다. 같은 명시 대상 재요청과 동시 요청에서 추가 지급이 없고 중간 저장 오류는 전체 롤백됨을 검증했다. 위의 일괄 대기 범위는 이제 자동 코드 배정 API에 해당한다.
