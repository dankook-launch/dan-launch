\set ON_ERROR_STOP on
\pset pager off
SELECT version();
SELECT c.relname,c.reloptions,pg_relation_size(c.oid) AS heap_bytes,pg_indexes_size(c.oid) AS index_bytes,pg_total_relation_size(c.oid) AS total_bytes FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND c.relname IN ('wallet','payment','transfer','request_key') ORDER BY c.relname;
SELECT 'wallet' AS name,count(*) AS rows,round(avg(pg_column_size(w))) AS avg_row_bytes FROM wallet w UNION ALL SELECT 'payment',count(*),round(avg(pg_column_size(p))) FROM payment p UNION ALL SELECT 'transfer',count(*),round(avg(pg_column_size(t))) FROM transfer t UNION ALL SELECT 'request_key',count(*),round(avg(pg_column_size(k))) FROM request_key k;
SELECT indexrelname,pg_relation_size(indexrelid) AS bytes FROM pg_stat_user_indexes WHERE relname IN ('wallet','payment','transfer','request_key') ORDER BY relname,indexrelname;
\echo C06: filtered member history (running sum before filter)
EXPLAIN (ANALYZE,BUFFERS)
WITH my AS (SELECT wallet_id FROM wallet WHERE member_id=1),
moves AS (
 SELECT t.transfer_id,t.type,t.occurred_at,t.amount AS delta,t.payment_id,t.refund_id,t.settlement_id FROM transfer t JOIN my ON t.to_wallet_id=my.wallet_id
 UNION ALL
 SELECT t.transfer_id,t.type,t.occurred_at,-t.amount AS delta,t.payment_id,t.refund_id,t.settlement_id FROM transfer t JOIN my ON t.from_wallet_id=my.wallet_id
),running AS (SELECT m.*,SUM(m.delta) OVER (ORDER BY m.transfer_id) AS balance_after FROM moves m)
SELECT r.transfer_id,r.type,r.occurred_at,r.delta,r.balance_after,COALESCE(pj_pay.name,pj_ref.name,pj_set.name) AS project_name
FROM running r
LEFT JOIN payment pay ON pay.payment_id=r.payment_id
LEFT JOIN pledge pl_pay ON pl_pay.pledge_id=pay.pledge_id
LEFT JOIN project pj_pay ON pj_pay.project_id=COALESCE(pl_pay.project_id,pay.project_id)
LEFT JOIN refund rf ON rf.refund_id=r.refund_id
LEFT JOIN payment rpay ON rpay.payment_id=rf.payment_id
LEFT JOIN pledge pl_ref ON pl_ref.pledge_id=rpay.pledge_id
LEFT JOIN project pj_ref ON pj_ref.project_id=COALESCE(pl_ref.project_id,rpay.project_id)
LEFT JOIN settlement st ON st.settlement_id=r.settlement_id
LEFT JOIN project pj_set ON pj_set.project_id=st.project_id
WHERE r.type='CHARGE' AND r.occurred_at>=CURRENT_DATE-89 AND r.occurred_at<CURRENT_DATE+1
ORDER BY r.transfer_id DESC LIMIT 20 OFFSET 0;
\echo C07: revenue and balance from one statement snapshot
EXPLAIN (ANALYZE,BUFFERS)
SELECT COALESCE(SUM(r.amount) FILTER (WHERE r.type='REG_FEE' AND r.occurred_at>=CURRENT_DATE-89 AND r.occurred_at<CURRENT_DATE+1),0) AS reg_fee,
COALESCE(SUM(r.amount) FILTER (WHERE r.type='REFUND' AND r.occurred_at>=CURRENT_DATE-89 AND r.occurred_at<CURRENT_DATE+1),0) AS reg_refund,
COALESCE(SUM(r.amount) FILTER (WHERE r.type='FEE' AND r.occurred_at>=CURRENT_DATE-89 AND r.occurred_at<CURRENT_DATE+1),0) AS fee,
COALESCE(SUM(CASE WHEN r.type='REFUND' THEN -r.amount WHEN r.type IN ('REG_FEE','FEE') THEN r.amount ELSE 0 END),0) AS all_net,
(SELECT balance FROM wallet WHERE owner_type='PLATFORM') AS balance
FROM transfer r WHERE r.to_wallet_id=(SELECT wallet_id FROM wallet WHERE owner_type='PLATFORM') OR r.from_wallet_id=(SELECT wallet_id FROM wallet WHERE owner_type='PLATFORM');
