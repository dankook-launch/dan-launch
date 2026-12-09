#!/usr/bin/env python3
"""Measure actual 60s scheduler with isolated empty-funding synthetic projects."""
import argparse,concurrent.futures,hashlib,json,subprocess,time,uuid
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2]
def run(cmd,**kw):
 r=subprocess.run(cmd,capture_output=True,text=True,**kw)
 if r.returncode:raise RuntimeError(r.stderr+r.stdout)
 return r.stdout.strip()
def scenario(count,lock_seconds):
 token=uuid.uuid4().hex[:8];network='d-latency-'+token;db=network+'-db';app=network+'-app';started=[]
 def sql(q):return run(['docker','exec','-i',db,'psql','-XAtq','-U','launch','-d','launch','-v','ON_ERROR_STOP=1'],input=q)
 try:
  run(['docker','network','create',network]);started.append('network')
  run(['docker','run','--rm','-d','--name',db,'--network',network,'-e','POSTGRES_USER=launch','-e','POSTGRES_PASSWORD=latency-only','postgres:16']);started.append(db)
  for _ in range(60):
   if subprocess.run(['docker','exec',db,'pg_isready','-h','127.0.0.1','-U','launch'],capture_output=True).returncode==0:break
   time.sleep(1)
  for p in sorted((ROOT/'backend/src/main/resources/db/migration').glob('*.sql'),key=lambda p:int(p.name.split('__')[0][1:])):sql(p.read_text())
  sql(f"""INSERT INTO member(member_id,email,password_hash,name,privacy_consent_at) VALUES(1,'load@example.invalid','x','측정',now());
  SELECT setval(pg_get_serial_sequence('member','member_id'),1,true);
  INSERT INTO team(team_id,name) VALUES(1,'측정');
  INSERT INTO project(project_id,team_id,name,tagline,category,image_url,video_url,problem_description,progress_stage,goal_amount,start_at,end_at,release_due_date,status,benefit_policy)
  SELECT i,1,'측정 '||i,'합성','DIGITAL','https://example.invalid/x','https://example.invalid/v','측정','베타',10000,now()-interval '1 day',now()+interval '1 day',current_date+10,'ONGOING','CUMULATIVE' FROM generate_series(1,{count}) i;
  INSERT INTO wallet(owner_type,project_id) SELECT 'PROJECT',project_id FROM project;""")
  # SQL schema fixture intentionally bypasses Flyway; financial inserts are not part of this test.
  run(['docker','run','--rm','-d','--name',app,'--network',network,'-e',f'SPRING_DATASOURCE_URL=jdbc:postgresql://{db}:5432/launch','-e','DB_USER=launch','-e','DB_PASSWORD=latency-only','-e','SPRING_FLYWAY_ENABLED=false','-e','APP_SCHEDULER_DELAY_MS=60000','dan-launch-d-ops-app']);started.append(app)
  for _ in range(60):
   if 'Started LaunchApplication' in run(['docker','logs',app]):break
   time.sleep(1)
  else:raise RuntimeError('App timeout')
  # Wait for initial scheduler pass, then release all candidates at the same DB clock.
  time.sleep(2)
  sql("UPDATE project SET end_at=clock_timestamp();")
  lock=None;lock_seen=False
  if lock_seconds:
   lock=subprocess.Popen(['docker','exec','-i',db,'psql','-XAtq','-U','launch','-d','launch','-v','ON_ERROR_STOP=1'],stdin=subprocess.PIPE,stdout=subprocess.DEVNULL,stderr=subprocess.PIPE,text=True)
   lock.stdin.write(f"SET application_name='latency-holder'; BEGIN; SELECT project_id FROM project WHERE project_id=1 FOR SHARE; SELECT pg_sleep({lock_seconds}); COMMIT;\n");lock.stdin.close()
  start=time.monotonic();waiters=[]
  while time.monotonic()-start<280:
   pending=int(sql("SELECT count(*) FROM project WHERE status='ONGOING'"))
   blocked=int(sql("SELECT count(*) FROM pg_stat_activity WHERE cardinality(pg_blocking_pids(pid))>0"))
   if blocked:waiters.append({'elapsed_seconds':round(time.monotonic()-start,2),'blocked':blocked});lock_seen=True
   if not pending:break
   time.sleep(1)
  else:raise RuntimeError('Closing timeout')
  rows=json.loads(sql("SELECT json_agg(x ORDER BY project_id) FROM (SELECT project_id,status,extract(epoch FROM judged_at-end_at) AS latency_seconds FROM project) x"))
  assert len(rows)==count and all(r['status']=='FAILED' for r in rows)
  jobs=json.loads(sql("SELECT json_build_object('done',count(*) FILTER(WHERE status='DONE'),'failed',count(*) FILTER(WHERE status<>'DONE')) FROM job WHERE job_type='CLOSE'"))
  if lock_seconds:assert lock_seen and jobs['failed']>=1,(waiters,jobs)
  ic=[]
  for q in (ROOT/'backend/src/main/resources/settle/integrity.sql').read_text().split(';'):
   if q.strip():ic.append(int(sql('SELECT count(*) FROM ('+q+') v')))
  assert ic==[0,0,0,0]
  if lock:lock.wait(timeout=10)
  values=sorted(float(r['latency_seconds']) for r in rows)
  return {'count':count,'held_lock_seconds':lock_seconds,'delay_ms':60000,'latency_seconds':{'min':min(values),'median':values[len(values)//2],'max':max(values)},'projects':rows,'job_counts':jobs,'blocking_samples':waiters,'ic':ic,'postgres':sql('SELECT version()')}
 finally:
  for c in reversed(started):
   if c=='network':subprocess.run(['docker','network','rm',network],capture_output=True)
   else:subprocess.run(['docker','rm','-fv',c],capture_output=True)
def main():
 p=argparse.ArgumentParser();p.add_argument('--output',type=Path,required=True);a=p.parse_args()
 if a.output.exists():raise SystemExit('Do not overwrite evidence')
 result={'date':'2026-12-09','base':run(['git','rev-parse','HEAD'],cwd=ROOT),'scope':'Actual scheduler, synthetic zero-pledge projects, no normal API workload or SLA claim. Three runs in separate DBs concurrently share host resources.','source_sha256':hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),'scenarios':[]}
 try:
  with concurrent.futures.ThreadPoolExecutor(max_workers=3) as pool:
   futures={pool.submit(scenario,n,l):(n,l) for n,l in [(1,0),(50,0),(120,70)]}
   for f in concurrent.futures.as_completed(futures):
    r=f.result();result['scenarios'].append(r);print('PASS',r['count'],r['latency_seconds'],flush=True)
  result['result']='passed'
 except Exception as e:result['result']='failed';result['error']=str(e);raise
 finally:a.output.parent.mkdir(parents=True,exist_ok=True);a.output.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
if __name__=='__main__':main()
