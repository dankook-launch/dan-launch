#!/usr/bin/env python3
"""20-table unified synthetic capacity measurement; never connects to an existing DB."""
import argparse, hashlib, json, subprocess, time, uuid
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
COUNTS = {'member':(5000,1500),'team':(300,100),'team_member':(1200,400),'project':(200,200),'review':(260,260),'notice':(600,600),'benefit':(800,800),'pledge':(16000,16000),'pledge_benefit':(28000,28000),'wallet':(5201,1700),'payment':(26200,26200),'transfer':(29960,29960),'request_key':(30000,30000),'job':(500,500),'refund':(3500,3500),'settlement':(130,130),'settlement_item':(10400,10400),'delivery':(20000,20000),'email_log':(21000,21000),'reward_batch':(1800,1800)}
def augmentation(s):
    m=5000+1500*(s-1)
    return f"""
DELETE FROM wallet WHERE owner_type='PLATFORM'; -- replace migration seed with deterministic fixture IDs
UPDATE member SET department=CASE WHEN member_id%5=0 THEN NULL ELSE '소프트웨어학과' END;
UPDATE team SET description=repeat('팀 소개 ',10);
UPDATE project SET tagline=repeat('소개 ',15),problem_description=repeat('해결하려는 문제와 실제 구현 내용. ',25);
INSERT INTO team_member(team_id,member_id,role,status,joined_at,left_at)
SELECT (i-1)/4+1,i,CASE WHEN i%4=1 THEN 'LEADER' ELSE 'MEMBER' END,
CASE WHEN i%4=0 THEN 'LEFT' ELSE 'ACTIVE' END,'2026-01-01+09',CASE WHEN i%4=0 THEN '2026-01-02+09'::timestamptz END FROM generate_series(1,{1200+400*(s-1)}) i;
INSERT INTO review(project_id,review_round,requested_by,reviewer_id,decision,reason,decided_at)
SELECT i,1,1,2,'APPROVED','측정용 승인','2026-01-01+09' FROM generate_series(1,{200*s}) i;
INSERT INTO review(project_id,review_round,requested_by,reviewer_id,decision,reason,decided_at)
SELECT i,2,1,2,'APPROVED','측정용 재심','2026-01-02+09' FROM generate_series(1,{60*s}) i;
INSERT INTO notice(project_id,author_id,title,body) SELECT 1+(i-1)%{200*s},1,'진행 소식 '||i,repeat('프로젝트 진행 소식을 전달합니다. ',15) FROM generate_series(1,{600*s}) i;
INSERT INTO wallet(wallet_id,owner_type,member_id) SELECT i,'MEMBER',i FROM generate_series(1,{m}) i;
INSERT INTO wallet(wallet_id,owner_type,project_id) SELECT {m}+i,'PROJECT',i FROM generate_series(1,{200*s}) i;
INSERT INTO wallet(wallet_id,owner_type) VALUES ({m+200*s+1},'PLATFORM');
INSERT INTO payment(payment_id,member_id,type,amount) SELECT {16000*s}+i,1+(i-1)%{m},'CHARGE',30000 FROM generate_series(1,{10000*s}) i;
INSERT INTO payment(payment_id,member_id,type,amount,project_id) SELECT {26000*s}+i,1,'REG_FEE',10000,i FROM generate_series(1,{200*s}) i;
INSERT INTO transfer(type,amount,from_wallet_id,to_wallet_id,payment_id)
SELECT p.type,p.amount,CASE WHEN p.type='CHARGE' THEN NULL ELSE p.member_id END,
CASE WHEN p.type='CHARGE' THEN p.member_id WHEN p.type='REG_FEE' THEN {m+200*s+1} ELSE {m}+pl.project_id END,p.payment_id
FROM payment p LEFT JOIN pledge pl USING(pledge_id);
INSERT INTO transfer(type,amount,from_wallet_id,to_wallet_id,refund_id)
SELECT 'REFUND',r.amount,{m}+pl.project_id,p.member_id,r.refund_id FROM refund r JOIN payment p USING(payment_id) JOIN pledge pl USING(pledge_id);
INSERT INTO transfer(type,amount,from_wallet_id,to_wallet_id,settlement_id)
SELECT 'FEE',fee_amount,{m}+project_id,{m+200*s+1},settlement_id FROM settlement;
INSERT INTO transfer(type,amount,from_wallet_id,to_wallet_id,settlement_id)
SELECT 'PAYOUT',net_amount,{m}+project_id,1,settlement_id FROM settlement;
INSERT INTO request_key(request_key,member_id,action,status,result_type,result_id,created_at,updated_at)
SELECT md5('legacy-'||i)::uuid::text,1+(i-1)%{m},CASE WHEN i%20=0 THEN 'CANCEL' WHEN i%4=0 THEN 'PLEDGE' ELSE 'CHARGE' END,
CASE WHEN i%10=0 THEN 'FAILED' ELSE 'SUCCEEDED' END,CASE WHEN i%10=0 THEN 'INVALID_STATE' ELSE 'PAYMENT' END,
CASE WHEN i%10=0 THEN NULL ELSE i END,'2026-01-01+09'::timestamptz+i*interval '1 second','2026-01-01+09'::timestamptz+i*interval '1 second' FROM generate_series(1,{28000*s}) i;
INSERT INTO request_key(request_key,member_id,action,status,result_type,result_id,input_hash,failure_json)
SELECT md5('q3-'||i)::uuid::text,1+(i-1)%{m},'REWARD_BULK',CASE WHEN i%10=0 THEN 'FAILED' ELSE 'SUCCEEDED' END,
CASE WHEN i%10=0 THEN 'REWARD_NOT_ALLOWED' ELSE 'REWARD_BATCH' END,CASE WHEN i%10=0 THEN NULL ELSE i END,
md5('body-'||i)||md5('body-'||i),CASE WHEN i%10=0 THEN jsonb_build_object('code','REWARD_NOT_ALLOWED','status',409,'message','현재 상태에서는 리워드를 지급할 수 없습니다.','details',jsonb_build_object()) END FROM generate_series(1,{2000*s}) i;
INSERT INTO reward_batch(reward_batch_id,request_key,member_id,project_id,min_amount,input_count,assigned,skipped,leftover_codes)
SELECT i,md5('q3-'||i)::uuid::text,1+(i-1)%{m},1+(i-1)%{200*s},1000,10,10,0,0 FROM generate_series(1,{2000*s}) i WHERE i%10<>0;
VACUUM (FULL, ANALYZE);
"""
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--output',type=Path,required=True);a=p.parse_args()
    a.output.mkdir(parents=True,exist_ok=True)
    if any(a.output.iterdir()):raise SystemExit('Output directory must be empty')
    name='dan-launch-capacity-'+uuid.uuid4().hex[:10]
    def run(cmd,**kw):
        r=subprocess.run(cmd,capture_output=True,text=True,**kw)
        if r.returncode:raise RuntimeError(r.stderr+r.stdout)
        return r.stdout.strip()
    def sql(db,s):return run(['docker','exec','-i',name,'psql','-XAtq','-U','launch','-d',db,'-v','ON_ERROR_STOP=1'],input=s)
    started=False
    try:
        run(['docker','run','--rm','-d','--name',name,'-e','POSTGRES_USER=launch','-e','POSTGRES_PASSWORD=capacity-only','postgres:16']);started=True
        for _ in range(60):
            if subprocess.run(['docker','exec',name,'pg_isready','-h','127.0.0.1','-U','launch'],capture_output=True).returncode==0:break
            time.sleep(1)
        else:raise RuntimeError('DB timeout')
        migrations=sorted((ROOT/'backend/src/main/resources/db/migration').glob('*.sql'),key=lambda p:int(p.name.split('__')[0][1:]))
        base=ROOT/'ops/measurements/d-fixture.sql'
        report={'date':'2026-12-09','base':run(['git','rev-parse','HEAD'],cwd=ROOT),'postgres':sql('launch','SELECT version()'),'scope':'Unified synthetic 20-table storage, not financial integrity, actual growth, workload or production footprint. FK/CHECK/UNIQUE/triggers retained; FULL VACUUM compacted all tables.','assumptions':{'counts_initial_growth':COUNTS,'transfer':'29960 = 26200 payments + 3500 refunds + 260 settlements; common 30000 is approximate','request_key':'28000 legacy + 2000 Q3 per year; Q3 success 90%; UUID keys','retention':'no deletion; stable synthetic strings/state ratios; growth scenarios, NOT longitudinal observations','excluded':'WAL, catalogs, sequences, backups, OS, real MVCC bloat; financial IC checks deliberately not claimed'},'sources':{str(f.relative_to(ROOT)):hashlib.sha256(f.read_bytes()).hexdigest() for f in [*migrations,base,Path(__file__)]},'scenarios':{}}
        for year in [0,1,3]:
            db='capacity_'+str(year);sql('launch',f'CREATE DATABASE {db}')
            for f in migrations:sql(db,f.read_text())
            sql(db,base.read_text().replace(':scale',str(1+year)))
            sql(db,augmentation(1+year))
            names=sql(db,"SELECT string_agg(tablename,',' ORDER BY tablename) FROM pg_tables WHERE schemaname='public'").split(',')
            assert set(names)==set(COUNTS),(names,COUNTS)
            tables={}
            for t,(initial,growth) in COUNTS.items():
                r=json.loads(sql(db,f"SELECT json_build_object('rows',count(*),'average_row_bytes',avg(pg_column_size(t)),'table_bytes',pg_table_size('{t}'),'indexes_bytes',pg_indexes_size('{t}'),'total_bytes',pg_total_relation_size('{t}')) FROM {t} t"))
                assert r['rows']==initial+growth*year,(t,r)
                assert r['table_bytes']+r['indexes_bytes']==r['total_bytes']
                tables[t]=r
            report['scenarios'][str(year)]={'tables':tables,'total_bytes':sum(r['total_bytes'] for r in tables.values())}
            print('PASS year',year,report['scenarios'][str(year)]['total_bytes'],flush=True)
        (a.output/'all-capacity.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    finally:
        if started:subprocess.run(['docker','rm','-fv',name],capture_output=True)
if __name__=='__main__':main()
