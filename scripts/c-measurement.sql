-- 측정 전용의 빈 DB에 V1 적용 후 실행. 운영/시연 DB에서 실행하지 않는다.
\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN IF EXISTS(SELECT 1 FROM member) THEN RAISE EXCEPTION 'Empty measurement database required'; END IF; END $$;
INSERT INTO member(email,password_hash,name,privacy_consent_at)
SELECT 'measure-'||g||'@test.local','not-a-login-hash','측정'||g,clock_timestamp() FROM generate_series(1,5000) g;
INSERT INTO team(name) SELECT '측정팀'||g FROM generate_series(1,300) g;
INSERT INTO project(team_id,name,tagline,category,image_url,video_url,problem_description,progress_stage,goal_amount,start_at,end_at,release_due_date,status,benefit_policy,confirmed_amount,judged_at)
SELECT (g-1)%300+1,'측정 프로젝트'||g,'소개','DIGITAL','https://test/image','https://test/video','측정 데이터','베타',CASE WHEN g<=130 THEN 150000 ELSE 1000000 END,clock_timestamp()-interval '30 days',clock_timestamp()-interval '1 day',CURRENT_DATE+30,CASE WHEN g<=130 THEN 'SUCCEEDED' ELSE 'FAILED' END,'CUMULATIVE',800000,clock_timestamp() FROM generate_series(1,200) g;
INSERT INTO wallet(owner_type,member_id) SELECT 'MEMBER',member_id FROM member ORDER BY member_id;
INSERT INTO wallet(owner_type,project_id) SELECT 'PROJECT',project_id FROM project ORDER BY project_id;
INSERT INTO payment(member_id,type,amount) SELECT (g-1)%5000+1,'CHARGE',300000 FROM generate_series(1,10000) g;
INSERT INTO pledge(member_id,project_id,amount) SELECT (g-1)%5000+1,(g-1)%200+1,10000 FROM generate_series(1,16000) g;
INSERT INTO payment(member_id,type,amount,pledge_id) SELECT member_id,'PLEDGE',amount,pledge_id FROM pledge ORDER BY pledge_id;
INSERT INTO payment(member_id,type,amount,project_id) SELECT project_id,'REG_FEE',10000,project_id FROM project ORDER BY project_id;
INSERT INTO transfer(type,amount,to_wallet_id,payment_id) SELECT 'CHARGE',p.amount,w.wallet_id,p.payment_id FROM payment p JOIN wallet w ON w.member_id=p.member_id WHERE p.type='CHARGE' ORDER BY p.payment_id;
INSERT INTO transfer(type,amount,from_wallet_id,to_wallet_id,payment_id) SELECT 'PLEDGE',p.amount,m.wallet_id,w.wallet_id,p.payment_id FROM payment p JOIN pledge pl ON pl.pledge_id=p.pledge_id JOIN wallet m ON m.member_id=p.member_id JOIN wallet w ON w.project_id=pl.project_id WHERE p.type='PLEDGE' ORDER BY p.payment_id;
INSERT INTO transfer(type,amount,from_wallet_id,to_wallet_id,payment_id) SELECT 'REG_FEE',p.amount,m.wallet_id,w.wallet_id,p.payment_id FROM payment p JOIN wallet m ON m.member_id=p.member_id CROSS JOIN wallet w WHERE p.type='REG_FEE' AND w.owner_type='PLATFORM' ORDER BY p.payment_id;
INSERT INTO refund(payment_id,amount,reason,status,attempt_count,completed_at)
SELECT p.payment_id,p.amount,CASE WHEN row_number() OVER(ORDER BY p.payment_id)<=2000 THEN 'CANCEL' ELSE 'FUNDING_FAILED' END,'DONE',1,clock_timestamp() FROM payment p JOIN pledge pl USING(pledge_id) WHERE pl.project_id>130 ORDER BY p.payment_id LIMIT 3500;
UPDATE pledge pl SET status=CASE WHEN rf.reason='CANCEL' THEN 'CANCELED' ELSE 'REFUNDED' END,canceled_at=CASE WHEN rf.reason='CANCEL' THEN clock_timestamp() ELSE NULL END FROM payment p JOIN refund rf USING(payment_id) WHERE pl.pledge_id=p.pledge_id;
INSERT INTO transfer(type,amount,from_wallet_id,to_wallet_id,refund_id) SELECT 'REFUND',rf.amount,w.wallet_id,m.wallet_id,rf.refund_id FROM refund rf JOIN payment p USING(payment_id) JOIN pledge pl USING(pledge_id) JOIN wallet w ON w.project_id=pl.project_id JOIN wallet m ON m.member_id=p.member_id ORDER BY rf.refund_id;
INSERT INTO settlement(project_id,recipient_member_id,gross_amount,fee_amount,net_amount,status,paid_at) SELECT project_id,project_id,800000,48000,752000,'PAID',clock_timestamp() FROM project WHERE project_id<=130 ORDER BY project_id;
INSERT INTO settlement_item(settlement_id,payment_id,included_amount) SELECT s.settlement_id,p.payment_id,p.amount FROM settlement s JOIN pledge pl USING(project_id) JOIN payment p USING(pledge_id);
INSERT INTO transfer(type,amount,from_wallet_id,to_wallet_id,settlement_id) SELECT 'FEE',s.fee_amount,w.wallet_id,pw.wallet_id,s.settlement_id FROM settlement s JOIN wallet w USING(project_id) CROSS JOIN wallet pw WHERE pw.owner_type='PLATFORM' ORDER BY s.settlement_id;
INSERT INTO transfer(type,amount,from_wallet_id,to_wallet_id,settlement_id) SELECT 'PAYOUT',s.net_amount,w.wallet_id,m.wallet_id,s.settlement_id FROM settlement s JOIN wallet w USING(project_id) JOIN wallet m ON m.member_id=s.recipient_member_id ORDER BY s.settlement_id;
UPDATE wallet w SET balance=COALESCE((SELECT SUM(t.amount) FROM transfer t WHERE t.to_wallet_id=w.wallet_id),0)-COALESCE((SELECT SUM(t.amount) FROM transfer t WHERE t.from_wallet_id=w.wallet_id),0);
INSERT INTO request_key(request_key,member_id,action,status,result_type,result_id)
SELECT 'measure-payment-'||payment_id,member_id,type,'SUCCEEDED',CASE WHEN type='PLEDGE' THEN 'PLEDGE' ELSE 'PAYMENT' END,COALESCE(pledge_id,payment_id) FROM payment WHERE type IN ('CHARGE','PLEDGE');
INSERT INTO request_key(request_key,member_id,action,status,result_type,result_id)
SELECT 'measure-cancel-'||rf.refund_id,p.member_id,'CANCEL','SUCCEEDED','PLEDGE',p.pledge_id FROM refund rf JOIN payment p USING(payment_id) WHERE rf.reason='CANCEL';
COMMIT;
ANALYZE;
