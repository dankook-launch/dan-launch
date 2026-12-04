# 3.2 유도 데이터 표현 — D

기준 main `531f9a8`. 아래는 현재 구현 기준이며 리워드 기능의 완료를 뜻하지 않는다. 개념 설계서 9.4의 저장 유도 데이터와 연결하는 원고다.

| 저장값 | 원천·계산 | 저장 이유 | 갱신 경계·검사 |
|---|---|---|---|
| project.confirmed_amount | 마감 잠금 후 PAID 후원의 amount 합계 | 취소·환불 후에도 판정 당시 금액 유지 | project FOR UPDATE 후 보관 잔액과 대조, status·judged_at과 함께 확정. 이미 판정된 프로젝트 재실행은 변경하지 않음 |
| settlement.gross_amount | confirmed_amount | 정산 산식·포함 결제의 감사 기준 | 정산 생성 트랜잭션에서 상세 합계 대조, 지급 때 재검사 |
| settlement.fee_rate·fee_amount·net_amount | 프로젝트 요율 복사, FLOOR(gross×rate), gross−fee | 향후 정책 변경과 독립적으로 당시 산식 보존 | NUMERIC/BigDecimal, ck_settlement_amounts, IC-4 |
| settlement_item.included_amount | 마감 시 해당 payment.amount | 정산 포함 대상과 금액 고정 | PK·결제 UNIQUE·양수 CHECK; 지급 시 원결제/후원 금액·회원·프로젝트·PAID 상태 대조 |
| job.target_count·completed_count·failed_count | 해당 실행의 후보와 처리 결과 집계 | 운영 화면에서 실행별 처리 결과 조회 | ck_job_counts, 실행 시작/종료 기록. 현재 환불 상태 총계와 의미가 다름 |

`confirmed_amount`는 환불 후 다시 유효 후원액을 계산해서 덮어쓰면 안 된다. 목표 미달 환불로 pledge.status가 REFUNDED가 되어도 판정 당시 금액은 남는다. 팀 환불 진행률은 refund의 현재 상태를 조회하며 저장된 job 건수를 대신 사용하지 않는다.

정산 원장과 잔액은 C LedgerService.moveAll을 통해 같은 업무 트랜잭션에 반영한다. 성공 판정 후 출시·혜택 지급 가능 여부는 정산 PAID 여부와 별개인 요구사항이며, 출시 API와 리워드 업무의 실제 연결은 남아 있다.

근거: [ClosingRepository](../../backend/src/main/java/kr/ac/dankook/launch/settle/closing/ClosingRepository.java), [SettlementWorker](../../backend/src/main/java/kr/ac/dankook/launch/settle/settlement/SettlementWorker.java), [팀 조회](../../backend/src/main/java/kr/ac/dankook/launch/settle/settlement/TeamSettlementQueryService.java).
