"""Q3 matched before/after physical measurement on a disposable PostgreSQL container only.
Synthetic capacity fixture, NOT financial/demo data. Never accepts an existing database URL.
"""
import argparse, hashlib, json, subprocess, time, uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--output', type=Path, required=True)
args = parser.parse_args()
args.output.mkdir(parents=True, exist_ok=True)
if any(args.output.iterdir()): raise SystemExit('Output must be empty; previous evidence is preserved')
name = 'dan-launch-q3-physical-' + uuid.uuid4().hex[:10]
def run(cmd, **kw):
    r = subprocess.run(cmd, capture_output=True, text=True, encoding='utf-8', **kw)
    if r.returncode: raise RuntimeError(r.stderr + r.stdout)
    return r.stdout.strip()
def sql(db, text):
    return run(['docker','exec','-i',name,'psql','-U','launch','-d',db,'-XAtq','-v','ON_ERROR_STOP=1'], input=text)
def stats(db, table):
    result = json.loads(sql(db, f"""SELECT json_build_object('rows',count(*),'avg_row_bytes',avg(pg_column_size(t)),
      'heap_bytes',pg_relation_size('{table}'),'table_bytes',pg_table_size('{table}'),
      'indexes_bytes',pg_indexes_size('{table}'),'total_bytes',pg_total_relation_size('{table}')) FROM {table} t;"""))
    assert result['total_bytes'] == result['table_bytes'] + result['indexes_bytes']
    result['indexes'] = json.loads(sql(db, f"""SELECT json_agg(json_build_object('name',indexrelname,'bytes',pg_relation_size(indexrelid)))
       FROM pg_stat_user_indexes WHERE relname='{table}';"""))
    return result
def fixture(scale):
    return f"""
    INSERT INTO member(member_id,email,password_hash,name,privacy_consent_at)
      SELECT i,'physical-'||i||'@example.invalid',repeat('x',60),'측정용','2026-01-01+09'
      FROM generate_series(1,{5000+1500*(scale-1)}) i;
    INSERT INTO team(team_id,name) VALUES (1,'측정용');
    INSERT INTO project(project_id,team_id,name,tagline,category,image_url,video_url,problem_description,
       progress_stage,goal_amount,start_at,end_at,release_due_date,status,benefit_policy,confirmed_amount,judged_at)
      SELECT i,1,'Q3 공간 '||i,'측정','DIGITAL','https://example.invalid/i','https://example.invalid/v',
      '물리 측정 전용','BETA',10000,'2026-01-01+09','2026-02-01+09','2026-03-01','SUCCEEDED','CUMULATIVE',10000,'2026-02-02+09'
      FROM generate_series(1,{200*scale}) i;
    INSERT INTO benefit(project_id,min_amount,name,description) SELECT project_id,1000,'코드','측정' FROM project;
    INSERT INTO request_key(request_key,member_id,action,status,result_type,result_id,created_at,updated_at)
      SELECT md5('legacy-'||i)::uuid::text,1+(i-1)%{5000+1500*(scale-1)},
      CASE WHEN i%20=0 THEN 'CANCEL' WHEN i%4=0 THEN 'PLEDGE' ELSE 'CHARGE' END,
      CASE WHEN i%10=0 THEN 'FAILED' ELSE 'SUCCEEDED' END,
      CASE WHEN i%10=0 THEN 'INVALID_STATE' ELSE 'PAYMENT' END,
      CASE WHEN i%10=0 THEN NULL ELSE i END,
      '2026-01-01+09'::timestamptz+i*interval '1 second','2026-01-01+09'::timestamptz+i*interval '1 second'
      FROM generate_series(1,{28000*scale}) i;
    """
def q3(scale):
    return f"""
    INSERT INTO request_key(request_key,member_id,action,status,result_type,result_id,input_hash,failure_json,created_at,updated_at)
      SELECT md5('q3-'||i)::uuid::text,1+(i-1)%{5000+1500*(scale-1)},'REWARD_BULK',CASE WHEN i%10=0 THEN 'FAILED' ELSE 'SUCCEEDED' END,
      CASE WHEN i%10=0 THEN 'REWARD_NOT_ALLOWED' ELSE 'REWARD_BATCH' END,
      CASE WHEN i%10=0 THEN NULL ELSE i END,md5('body-'||i)||md5('body-'||i),
      CASE WHEN i%10=0 THEN jsonb_build_object('code','REWARD_NOT_ALLOWED','status',409,
        'message','현재 상태에서는 리워드를 지급할 수 없습니다.','details',jsonb_build_object()) ELSE NULL END,
      '2026-02-01+09'::timestamptz+i*interval '1 second','2026-02-01+09'::timestamptz+i*interval '1 second'
      FROM generate_series(1,{2000*scale}) i;
    INSERT INTO reward_batch(reward_batch_id,request_key,member_id,project_id,min_amount,input_count,assigned,skipped,leftover_codes)
      SELECT i,md5('q3-'||i)::uuid::text,1+(i-1)%{5000+1500*(scale-1)},1+(i-1)%{200*scale},1000,10,10,0,0
      FROM generate_series(1,{2000*scale}) i WHERE i%10<>0;
    """

started=False
try:
    run(['docker','run','-d','--rm','--name',name,'-e','POSTGRES_USER=launch','-e','POSTGRES_PASSWORD=physical-only','postgres:16'])
    started=True
    for _ in range(60):
        try:
            sql('launch','SELECT 1'); break
        except RuntimeError: time.sleep(1)
    else: raise RuntimeError('PostgreSQL not ready')
    migration=ROOT/'backend/src/main/resources/db/migration'
    paths=[migration/'V1__baseline.sql',migration/'V301__c_bound_reward_requests.sql',migration/'V401__d_reward_batch.sql']
    result={'scope':'Matched UUID-key synthetic capacity fixture; no financial integrity or SLA claim',
      'postgres':sql('launch','SELECT version()'),
      'assumptions':{'legacy_requests_initial':28000,'q3_requests_initial':2000,'q3_failure_ratio':0.1,
       'q3_success_batches_initial':1800,'codes_per_success_batch':10,'annual_growth':'initial count per year; 1/2/4 scales',
       'members':'5000 + 1500 per year; round-robin ownership, distinct per-request timestamps',
       'retention':'no cleanup; fixed synthetic failures, no full code text in these two tables'},
      'migrations':{p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in paths},'scales':{}}
    for scale in [1,2,4]:
        variants={}
        for current in [False,True]:
            db=f'q3_{scale}_{int(current)}'; sql('launch',f'CREATE DATABASE {db};')
            for p in paths if current else paths[:1]: sql(db,p.read_text(encoding='utf-8'))
            sql(db,fixture(scale))
            if current: sql(db,q3(scale))
            sql(db,'VACUUM (ANALYZE);')
            tables={t:stats(db,t) for t in (['request_key','reward_batch'] if current else ['request_key'])}
            assert tables['request_key']['rows']==(30000 if current else 28000)*scale
            if current: assert tables['reward_batch']['rows']==1800*scale
            variants['after' if current else 'before']=tables
        variants['combined_delta_bytes']=sum(t['total_bytes'] for t in variants['after'].values())-variants['before']['request_key']['total_bytes']
        result['scales'][str(scale)]=variants
    (args.output/'q3-physical-measurement.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')
    print(json.dumps({s:{'before':v['before']['request_key']['total_bytes'],'request_key':v['after']['request_key']['total_bytes'],
      'reward_batch':v['after']['reward_batch']['total_bytes'],'delta':v['combined_delta_bytes']} for s,v in result['scales'].items()},indent=2))
finally:
    if started: run(['docker','rm','-f',name])
