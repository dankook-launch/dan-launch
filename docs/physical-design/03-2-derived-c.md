# 3.2 유도 데이터 — wallet.balance

`balance = SUM(입금) - SUM(출금)`이며 IC-1이 모든 지갑에 대해 검증한다. 잔액은 헤더·후원 미리보기에서 자주 읽으므로 저장하여 PK/UNIQUE 조회 한 번으로 반환한다. 읽기 후 비교·출금 사이 경쟁을 피하려면 `UPDATE wallet SET balance=balance-:amount WHERE wallet_id=:id AND balance>=:amount`의 영향 행 수로 성공 여부를 판정한다.

LedgerService만 지갑을 잠그고 balance를 변경한다. 입금·출금·transfer INSERT는 호출자의 동일 트랜잭션에 참여하며 실패 시 모두 롤백한다. 0원 이동은 허용하지 않는다. 정산의 FEE와 PAYOUT은 moveAll로 묶는다.

거래별 처리 후 잔액은 별도 저장하지 않는다. 해당 지갑의 입금·출금을 UNION ALL한 뒤 transfer_id 오름차순 SUM(delta) 윈도 함수로 계산한다. 그 다음에 기간·유형 필터와 최신순 페이지를 적용한다. 필터 뒤에 누적합을 계산하면 첫 행의 시작 잔액이 사라진다. WalletQueryIntegrationTest의 C06은 충전 30,000 → 등록비 −10,000 → 충전 5,000에서 충전만 조회해도 마지막 잔액이 25,000임을 검증한다.
