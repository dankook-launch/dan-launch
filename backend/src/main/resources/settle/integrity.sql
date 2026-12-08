-- [IC-1] 지갑 잔액 = 원장 입금 합계 - 출금 합계 (BR-16) : 결과 0행이면 정상
SELECT w.wallet_id, w.owner_type, w.balance,
       COALESCE(i.total, 0) - COALESCE(o.total, 0) AS ledger_net
FROM wallet w
LEFT JOIN (SELECT to_wallet_id AS wid, SUM(amount) AS total FROM transfer GROUP BY to_wallet_id) i ON i.wid = w.wallet_id
LEFT JOIN (SELECT from_wallet_id AS wid, SUM(amount) AS total FROM transfer
           WHERE from_wallet_id IS NOT NULL GROUP BY from_wallet_id) o ON o.wid = w.wallet_id
WHERE w.balance <> COALESCE(i.total, 0) - COALESCE(o.total, 0);

-- [IC-2] 선착순 정원 = 남은 자리 + 부여(GRANTED) 자리 (BR-08) : 0행이면 정상
SELECT b.project_id, b.min_amount, b.capacity, b.remaining,
       COUNT(pb.pledge_id) FILTER (WHERE pb.status = 'GRANTED') AS granted
FROM benefit b
LEFT JOIN pledge_benefit pb ON pb.project_id = b.project_id AND pb.min_amount = b.min_amount
WHERE b.capacity IS NOT NULL
GROUP BY b.project_id, b.min_amount, b.capacity, b.remaining
HAVING b.capacity <> b.remaining + COUNT(pb.pledge_id) FILTER (WHERE pb.status = 'GRANTED');

-- [IC-3] 프로젝트 보관 지갑 잔액 = 유효 후원액 - (지급 완료된 정산 총액) (BR-17) : 0행이면 정상
SELECT p.project_id, p.status, w.balance,
       COALESCE(pl.paid_sum, 0) - COALESCE(CASE WHEN s.status = 'PAID' THEN s.gross_amount END, 0) AS expected
FROM project p
JOIN wallet w ON w.project_id = p.project_id
LEFT JOIN (SELECT project_id, SUM(amount) AS paid_sum FROM pledge WHERE status = 'PAID' GROUP BY project_id) pl
       ON pl.project_id = p.project_id
LEFT JOIN settlement s ON s.project_id = p.project_id
WHERE w.balance <> COALESCE(pl.paid_sum, 0) - COALESCE(CASE WHEN s.status = 'PAID' THEN s.gross_amount END, 0);

-- [IC-4] 정산 산식·포함 결제·원장 (BR-12) : 0행이면 정상
SELECT s.settlement_id, s.project_id, s.gross_amount, s.fee_amount, s.net_amount,
       p.confirmed_amount, it.item_sum, tf.fee_tf, tf.payout_tf
FROM settlement s
JOIN project p ON p.project_id = s.project_id
LEFT JOIN (SELECT settlement_id, SUM(included_amount) AS item_sum FROM settlement_item GROUP BY settlement_id) it
       ON it.settlement_id = s.settlement_id
LEFT JOIN (SELECT settlement_id,
                  SUM(amount) FILTER (WHERE type = 'FEE')    AS fee_tf,
                  SUM(amount) FILTER (WHERE type = 'PAYOUT') AS payout_tf
           FROM transfer WHERE settlement_id IS NOT NULL GROUP BY settlement_id) tf
       ON tf.settlement_id = s.settlement_id
WHERE s.fee_amount <> FLOOR(s.gross_amount * s.fee_rate)
   OR s.fee_amount + s.net_amount <> s.gross_amount
   OR s.gross_amount <> p.confirmed_amount
   OR s.gross_amount <> COALESCE(it.item_sum, 0)
   OR (s.status = 'PAID' AND (COALESCE(tf.fee_tf, 0) <> s.fee_amount OR COALESCE(tf.payout_tf, 0) <> s.net_amount))
   OR (s.status <> 'PAID' AND (tf.fee_tf IS NOT NULL OR tf.payout_tf IS NOT NULL));
