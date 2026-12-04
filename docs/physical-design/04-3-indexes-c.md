# 4.3 인덱스 — C

| 인덱스 | 지원 질의·제약 |
|---|---|
| pk_wallet | 지갑 ID 조회·잠금 |
| uq_wallet_member / uq_wallet_project | 소유자 지갑 ID 조회, 지갑 1개 보장 |
| ux_wallet_platform | `(1) WHERE owner_type='PLATFORM'`, 플랫폼 지갑 1개 |
| pk_payment / uq_payment_pledge | 결제 ID·후원 원결제 조회 |
| ux_payment_reg_fee | project_id 부분 UNIQUE, 첫 등록비 1회 |
| ix_payment_member_paid | 회원 결제 일시 역순 |
| pk_transfer | 원장 식별자·처리 순서 |
| ix_transfer_from_wallet | (from_wallet_id,transfer_id), 출금 지갑 NULL 제외 |
| ix_transfer_to_wallet | (to_wallet_id,transfer_id), 입금 내역 |
| uq_transfer_payment / uq_transfer_refund | 결제·환불당 원장 중복 방지 |
| ux_transfer_settlement_type | (settlement_id,type), 정산당 FEE·PAYOUT 한 개씩 |
| pk_request_key | 선점 ON CONFLICT와 replay 단건 조회 |
| ix_request_key_member_created | 회원별 요청 이력 |

## 실제 측정

2026-12-04 PostgreSQL 16.14 Docker, 별도 launch_c_measure DB. V1 원본 적용 후 scripts/c-measurement.sql로 member 5,000, project 200, wallet 5,201, payment 26,200, transfer 29,960, request_key 28,000을 생성하고 ANALYZE했다. C 소유 데이터의 측정용 fixture이며 D의 실제 시연 로더를 대체하지 않는다. 생성 뒤 IC-1~4는 모두 0행이었다.

재현 질의는 scripts/c-explain.sql, 전체 원문은 evidence/c-measurement.txt다. 서버/클라이언트 로컬 캐시 상태가 포함된 단일 실행이며 운영 SLA 또는 p95 지표가 아니다.

| 질의 | 관찰한 실행계획 | 실행 시간 | 공유 버퍼 hit |
|---|---|---|---|
| C06 회원 1, CHARGE 필터·최신 20개 | uq_wallet_member → ix_transfer_to_wallet Bitmap / ix_transfer_from_wallet Index → Sort → WindowAgg(8행) → 유형 필터(6행 제거) → 결과 2행 | 1.333 ms | 29 |
| C07 플랫폼 수입·잔액 | ux_wallet_platform → 양방향 transfer BitmapOr → 330행 집계 | 0.402 ms | 18 |

C06의 WindowAgg가 유형 필터보다 먼저 실행되어 처리 후 잔액을 보존함을 확인했다. C07은 테이블 전체 스캔 대신 지갑 방향 인덱스를 합쳐 플랫폼 거래만 읽었다. WHERE/필터 특성에 따라 계획은 달라질 수 있으며 강제 인덱스 힌트나 임의 enable_seqscan 변경은 사용하지 않았다.
