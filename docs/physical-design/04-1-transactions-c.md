# 4.1 트랜잭션 분석 — C

| 트랜잭션 | API·호출 | 읽기 | 삽입 | 수정 | 빈도 |
|---|---|---|---|---|---|
| 회원 지갑 생성 | A 가입 → WalletService | 없음 | wallet | 없음 | 가입당 1회 |
| 프로젝트 지갑 생성 | A 모집 시작 → WalletService | wallet | wallet | 없음 | 모집 시작당 1회 |
| 충전 | POST /api/me/wallet/charges | request_key, wallet, payment(replay) | request_key, payment, transfer | wallet, request_key | 피크 20/분 (공통 14.1) |
| 잔액 조회 | GET /api/me/wallet | wallet | 없음 | 없음 | 헤더·지갑 진입, 미측정 |
| 거래 내역 | GET /api/me/wallet/transfers | wallet, transfer, payment, pledge, project, refund, settlement | 없음 | 없음 | 화면·필터·페이지, 미측정 |
| 플랫폼 수입 | GET /api/admin/revenue | wallet, transfer, payment, pledge, project, refund, settlement | 없음 | 없음 | 관리자 조회, 미측정 |
| 원장 이동 | A/B/D → LedgerService | wallet(FOR UPDATE) | transfer | wallet | 상위 업무 트랜잭션에 포함 |

잠금은 request_key 선점 후 모든 관련 wallet_id 오름차순이다. 출금/입금은 영향 행 확인, 원장 이동은 같은 트랜잭션에서 끝낸다. 거래 내역의 WHERE는 wallet.member_id, type, occurred_at이며 JOIN은 원인 FK와 project_id, ORDER BY는 transfer_id다. 수입은 플랫폼 wallet_id를 기준으로 양방향 transfer를 찾는다. 지원 인덱스와 실행계획은 04-3-indexes-c.md에 기록한다.

통합 19개 테이블 교차표는 04-1-matrix.md다. 이 문서의 빈도는 가정과 측정을 구분하며 임의 TPS를 실측으로 적지 않는다.
