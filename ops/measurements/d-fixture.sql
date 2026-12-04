-- Synthetic PHYSICAL measurement only, never demo/financial validation.
-- Runner creates a disposable container and fresh database. psql variable: scale=1,2,4.
-- All FK/CHECK/UNIQUE/append-only protections remain enabled. No production connection is accepted.
BEGIN;
SET TIME ZONE 'Asia/Seoul';
INSERT INTO member(member_id,email,password_hash,name,privacy_consent_at)
SELECT i,'physical-'||i||'@example.invalid',repeat('x',60),'측정회원'||i,'2026-01-01+09'
FROM generate_series(1,5000+1500*(:scale-1)) i;
INSERT INTO team(team_id,name)
SELECT i,'측정팀'||i FROM generate_series(1,300+100*(:scale-1)) i;
INSERT INTO project(project_id,team_id,name,tagline,category,image_url,video_url,
 problem_description,progress_stage,goal_amount,start_at,end_at,release_due_date,status,
 benefit_policy,confirmed_amount,judged_at)
SELECT i,1+(i-1)%(300+100*(:scale-1)),'물리설계 프로젝트 '||i,'측정 전용','DIGITAL',
 'https://example.invalid/image','https://example.invalid/video','합성 데이터','BETA',
 CASE WHEN (i-1)%200<130 THEN 150000 ELSE 200000 END,
 '2025-12-01+09'::timestamptz,'2026-01-01+09'::timestamptz+ i*interval '1 second','2026-03-01',
 CASE WHEN (i-1)%200<130 THEN 'SUCCEEDED' WHEN (i-1)%200<190 THEN 'FAILED' ELSE 'ONGOING' END,
 'CUMULATIVE',CASE WHEN (i-1)%200<150 THEN 160000 WHEN (i-1)%200<190 THEN 80000 END,
 CASE WHEN (i-1)%200<190 THEN '2026-01-02+09'::timestamptz END
FROM generate_series(1,200*:scale) i;
INSERT INTO benefit(project_id,min_amount,name,description)
SELECT p.project_id,CASE b WHEN 1 THEN 1000 WHEN 2 THEN 2000 WHEN 3 THEN 5000 ELSE 10000 END,'혜택 '||b,'물리설계 측정용 혜택'
FROM project p CROSS JOIN generate_series(1,4) b;
INSERT INTO pledge(pledge_id,member_id,project_id,amount,status,pledged_at)
SELECT i,1+(i-1)%(5000+1500*(:scale-1)),1+(i-1)/80,CASE WHEN (i-1)%16000<12000 THEN 2000 ELSE 1000 END,
 CASE WHEN (i-1)%16000 BETWEEN 10600 AND 13899 THEN 'REFUNDED' ELSE 'PAID' END,
 '2025-12-15+09'::timestamptz+i*interval '1 second'
FROM generate_series(1,16000*:scale) i;
INSERT INTO pledge_benefit(pledge_id,project_id,min_amount)
SELECT pledge_id,project_id,1000 FROM pledge;
INSERT INTO pledge_benefit(pledge_id,project_id,min_amount)
SELECT pledge_id,project_id,2000 FROM pledge WHERE (pledge_id-1)%16000<12000;
INSERT INTO payment(payment_id,member_id,type,amount,pledge_id,paid_at)
SELECT pledge_id,member_id,'PLEDGE',amount,pledge_id,pledged_at FROM pledge;
INSERT INTO refund(refund_id,payment_id,amount,reason,status,attempt_count,last_error,completed_at)
SELECT block*3500+i,block*16000+10400+i,CASE WHEN i<=1600 THEN 2000 ELSE 1000 END,'FUNDING_FAILED',
 CASE WHEN i<=100 THEN 'PENDING' WHEN i<=200 THEN 'FAILED' ELSE 'DONE' END,
 CASE WHEN i<=100 THEN 0 ELSE 1 END,
 CASE WHEN i>100 AND i<=200 THEN '측정용 실패: 재실행 대기' END,
 CASE WHEN i>200 THEN '2026-01-03+09'::timestamptz END
FROM generate_series(0,:scale-1) block CROSS JOIN generate_series(1,3500) i;
INSERT INTO settlement(settlement_id,project_id,recipient_member_id,gross_amount,fee_rate,
 fee_amount,net_amount,status,paid_at,last_error)
SELECT block*130+i,block*200+i,CASE WHEN i<=118 THEN 1 END,160000,0.06,9600,150400,
 CASE WHEN i<=118 THEN 'PAID' WHEN i<=124 THEN 'FAILED' ELSE 'PENDING' END,
 CASE WHEN i<=118 THEN '2026-01-04+09'::timestamptz END,
 CASE WHEN i BETWEEN 119 AND 124 THEN '측정용 실패: 지급 대기' END
FROM generate_series(0,:scale-1) block CROSS JOIN generate_series(1,130) i;
INSERT INTO settlement_item(settlement_id,payment_id,included_amount)
SELECT s.settlement_id,pay.payment_id,pay.amount FROM settlement s
JOIN pledge pl USING(project_id) JOIN payment pay USING(pledge_id);
INSERT INTO job(job_id,project_id,job_type,status,target_count,completed_count,failed_count,started_at,ended_at)
SELECT i,1+(i-1)%(200*:scale),
 CASE i%3 WHEN 0 THEN 'CLOSE' WHEN 1 THEN 'REFUND' ELSE 'SETTLE' END,
 CASE WHEN i%10=0 THEN 'PARTIAL_FAIL' ELSE 'DONE' END,
 1,CASE WHEN i%10=0 THEN 0 ELSE 1 END,CASE WHEN i%10=0 THEN 1 ELSE 0 END,
 '2026-01-04+09'::timestamptz+i*interval '1 minute',
 '2026-01-04+09'::timestamptz+i*interval '1 minute'+interval '1 second'
FROM generate_series(1,500*:scale) i;
INSERT INTO delivery(delivery_id,pledge_id,project_id,min_amount,method,code_url,memo,status,delivered_by,delivered_at)
SELECT block*20000+i,block*16000+1+(i-1)/2,block*200+1+((i-1)/2)/80,
 1000*(1+(i-1)%2),'EMAIL','https://example.invalid/reward/'||md5((block*20000+i)::text),
 '수령 안내: 사이트에서도 확인 가능합니다.',
 CASE WHEN i BETWEEN 1001 AND 1500 THEN 'FAILED' ELSE 'SENT' END,1,'2026-01-05+09'
FROM generate_series(0,:scale-1) block CROSS JOIN generate_series(1,20000) i;
INSERT INTO email_log(delivery_id,attempt_no,recipient_email,subject,body,result,sent_at)
SELECT d.delivery_id,1,m.email,'단국 Launch 혜택 지급 안내',
 '안녕하세요. 후원해 주셔서 감사합니다. 아래 주소에서 혜택을 확인해 주세요. '||d.code_url||
 ' 문의 시 프로젝트와 후원 내역을 함께 알려 주세요.',
 CASE WHEN (d.delivery_id-1)%20000<1500 THEN 'FAILED' ELSE 'SUCCESS' END,'2026-01-05+09'
FROM delivery d JOIN pledge pl USING(pledge_id) JOIN member m USING(member_id);
INSERT INTO email_log(delivery_id,attempt_no,recipient_email,subject,body,result,sent_at)
SELECT delivery_id,2,recipient_email,subject,body,'SUCCESS','2026-01-06+09'
FROM email_log WHERE (delivery_id-1)%20000<1000;
COMMIT;
VACUUM (ANALYZE);
