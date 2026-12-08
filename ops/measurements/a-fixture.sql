-- Physical sizing only: synthetic A rows, not financial demo data.
-- psql variable year=0/1/3. No existing application database is targeted.
INSERT INTO member(member_id,email,password_hash,name,department,privacy_consent_at)
SELECT i,'measure-'||i||'@example.test',repeat('h',60),'측정회원'||i,
 CASE WHEN i%5=0 THEN NULL ELSE '소프트웨어학과' END,'2026-12-01+09'
FROM generate_series(1,5000+1500*:year) i;
INSERT INTO team(team_id,name,description)
SELECT i,'측정팀'||i,repeat('팀 소개 ',10) FROM generate_series(1,300+100*:year) i;
INSERT INTO team_member(team_id,member_id,joined_at,role,status,left_at)
SELECT (i-1)/4+1,i,'2026-12-01+09',CASE WHEN i%4=1 THEN 'LEADER' ELSE 'MEMBER' END,
 CASE WHEN i%4=0 THEN 'LEFT' ELSE 'ACTIVE' END,
 CASE WHEN i%4=0 THEN '2026-12-02+09'::timestamptz ELSE NULL END
FROM generate_series(1,1200+400*:year) i;
INSERT INTO project(project_id,team_id,name,tagline,category,image_url,video_url,problem_description,
 progress_stage,goal_amount,start_at,end_at,release_due_date,status,benefit_policy)
SELECT i,(i-1)%(300+100*:year)+1,'측정 프로젝트 '||i,repeat('소개 ',15),'DIGITAL',
 'https://example.test/image/'||i,'https://example.test/video/'||i,repeat('해결하려는 문제와 실제 구현 내용. ',25),
 '베타',150000,'2026-12-01+09','2026-12-31+09','2027-01-31',
 CASE WHEN i%10=0 THEN 'APPROVED' WHEN i%10 IN (1,2) THEN 'IN_REVIEW' ELSE 'DRAFT' END,'CUMULATIVE'
FROM generate_series(1,200*(1+:year)) i;
INSERT INTO review(project_id,review_round,requested_by,requested_at,reviewer_id,decision,reason,decided_at)
SELECT i,1,1,'2026-12-01+09'::timestamptz+i*interval '1 minute',
 CASE WHEN i%10 IN (1,2) THEN NULL ELSE 2 END,
 CASE WHEN i%10 IN (1,2) THEN NULL ELSE 'REVISION' END,
 CASE WHEN i%10 IN (1,2) THEN NULL ELSE '설명 보완' END,
 CASE WHEN i%10 IN (1,2) THEN NULL ELSE '2026-12-02+09'::timestamptz END
FROM generate_series(1,200*(1+:year)) i;
INSERT INTO review(project_id,review_round,requested_by,requested_at,reviewer_id,decision,decided_at)
SELECT i,2,1,'2026-12-03+09',2,'APPROVED','2026-12-04+09'
FROM generate_series(1,60*(1+:year)) i;
INSERT INTO notice(project_id,author_id,title,body,created_at)
SELECT (i-1)%(200*(1+:year))+1,1,'진행 소식 '||i,repeat('프로젝트 진행 소식을 전달합니다. ',15),
 '2026-12-01+09'::timestamptz+i*interval '1 minute'
FROM generate_series(1,600*(1+:year)) i;
VACUUM ANALYZE;
