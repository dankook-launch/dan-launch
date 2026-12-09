#!/usr/bin/env python3
"""Verify only manage.py's dedicated local stack. Leaves restored DB active, source preserved."""
import argparse,datetime,http.cookiejar,json,subprocess,time,urllib.error,urllib.request,uuid
from pathlib import Path
import manage as m
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--output',type=Path,default=m.ROOT/'docs/physical-design/evidence/d-local-operations.json')
OUT=p.parse_args().output
if OUT.exists():raise SystemExit('Preserve previous evidence; use a fresh checkout/output')
report={'date':'2026-12-09','base':m.run(['git','rev-parse','HEAD'],cwd=m.ROOT),'scope':'Dedicated LOCAL Docker, real APIs, restricted app role; not remote deployment, long-term observation or disaster RTO','checks':[]}
def check(name,details=None):
 report['checks'].append({'name':name,'details':details});print('PASS '+name,flush=True)
def execjob(*args):return m.run(['docker','exec','dan-launch-d-ops-jobs-1',*args])
class Api:
 def __init__(self):
  self.jar=http.cookiejar.CookieJar();self.open=urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))
 def req(self,path,body=None,key=None,expected=200):
  headers={'Content-Type':'application/json'}
  if key:headers['Idempotency-Key']=key
  for c in self.jar:
   if c.name=='XSRF-TOKEN':headers['X-XSRF-TOKEN']=c.value
  r=urllib.request.Request('http://127.0.0.1:18081'+path,data=None if body is None else json.dumps(body).encode(),headers=headers)
  try:res=self.open.open(r,timeout=15)
  except urllib.error.HTTPError as e:res=e
  with res:status=res.status;data=res.read()
  assert status==expected,(path,status,data.decode())
  return json.loads(data) if data else None
 def login(self,email):
  self.req('/api/auth/me',expected=401);self.req('/api/auth/login',{'email':email,'password':'demo1234!'});self.req('/api/auth/me')
def ic(db):
 sql=(m.ROOT/'backend/src/main/resources/settle/integrity.sql').read_text()
 r=[int(m.sql('SELECT count(*) FROM ('+x+') violations;',db)) for x in sql.split(';') if x.strip()]
 assert r==[0,0,0,0],r
 return r
def snapshot(db):
 return m.sql("SELECT json_build_object('wallets',(SELECT json_agg(w ORDER BY wallet_id) FROM wallet w),'requests',(SELECT json_agg(r ORDER BY request_key) FROM request_key r),'batches',(SELECT json_agg(b ORDER BY reward_batch_id) FROM reward_batch b),'refunds',(SELECT json_agg(f ORDER BY refund_id) FROM refund f))",db)
try:
 s=m.config();m.roles(s,'launch');m.environment(s,db='launch');m.compose('up','-d','app','jobs');m.ready()
 check('app uses restricted runtime role',m.sql("SELECT string_agg(DISTINCT usename,',') FROM pg_stat_activity WHERE datname='launch' AND application_name='PostgreSQL JDBC Driver'"))
 assert m.sql("SELECT count(*) FROM pg_stat_activity WHERE datname='launch' AND application_name='PostgreSQL JDBC Driver' AND usename='launch'")=='0'
 m.sql((m.ROOT/'ops/verify-db-roles.sql').read_text());check('C role matrix incl reward_batch INSERT and no UPDATE/DELETE')
 # Reproduce the old omission safely, only in an uncommitted privilege transaction.
 assert m.sql("BEGIN; REVOKE INSERT ON reward_batch FROM launch_app; SELECT has_table_privilege('launch_app','reward_batch','INSERT'); ROLLBACK;")=='f'
 check('pre-fix missing reward_batch INSERT reproduced and rolled back')
 assert m.sql("SELECT has_table_privilege('launch_monitor','member','SELECT') OR has_table_privilege('launch_backup','wallet','UPDATE')")=='f'
 check('monitor cannot read member; backup cannot update wallets')
 m.sql('BEGIN; SET LOCAL ROLE launch_app; SELECT team_id FROM team LIMIT 1 FOR UPDATE; ROLLBACK;');check('restricted team row lock succeeds without table-wide UPDATE')
 denied=subprocess.run(['docker','exec','-i','dan-launch-d-ops-db-1','psql','-XAtq','-U','launch','-d','launch','-v','ON_ERROR_STOP=1'],input='BEGIN; SET LOCAL ROLE launch_app; UPDATE reward_batch SET assigned=assigned; ROLLBACK;',text=True,capture_output=True)
 assert denied.returncode!=0 and 'permission denied' in denied.stderr;check('actual SQL reward_batch UPDATE denied')
 cron=execjob('cat','/etc/cron.d/dan-launch');assert '0 0 * * *' in cron
 assert execjob('cat','/etc/timezone')=='Asia/Seoul'
 check('daily midnight Asia/Seoul cron installed',cron)
 # Exercise the actual cron daemon once without changing its daily production schedule.
 probe_started=datetime.datetime.now(datetime.timezone.utc)
 execjob('bash','-c',"printf '%s\\n' 'SHELL=/bin/bash' 'PATH=/usr/local/bin:/usr/bin:/bin' '* * * * * root flock -n /run/launch-backup.lock python3 /workspace/ops/runtime/job.py backup >> /metrics/probe.log 2>&1' > /etc/cron.d/launch-probe; chmod 644 /etc/cron.d/launch-probe")
 try:
  for _ in range(80):
   try:
    backup=json.loads(execjob('cat','/metrics/backup-latest.json'))
    if backup['ok'] and datetime.datetime.fromisoformat(backup['at'])>=probe_started:break
   except RuntimeError:pass
   time.sleep(1)
  else:raise RuntimeError('Cron backup not observed')
 finally:execjob('rm','-f','/etc/cron.d/launch-probe')
 check('actual cron-triggered backup succeeded',backup)
 for _ in range(10):
  initial=json.loads(execjob('cat','/metrics/monitor-latest.json'))
  if initial['ok']:break
  time.sleep(1)
 for _ in range(80):
  current=json.loads(execjob('cat','/metrics/monitor-latest.json'))
  if current['at']!=initial['at']:break
  time.sleep(1)
 else:raise RuntimeError('Recurring monitor not observed')
 assert initial['ok'] and current['ok'];check('two scheduled aggregate monitoring samples',{'first':initial,'second':current})
 # Successful demo project is found via DB metadata, business state is never changed by SQL.
 pid=int(m.sql("SELECT project_id FROM project WHERE name='P3'"))
 for _ in range(250):
  if m.sql(f"SELECT status FROM settlement WHERE project_id={pid}")=='PAID':break
  time.sleep(1)
 else:raise RuntimeError('Demo automatic settlement timeout')
 a=Api();a.login('s1@dankook.ac.kr');groups=a.req(f'/api/manage/projects/{pid}/rewards/groups')['groups'];eligible=[g for g in groups if g['undelivered']==3];assert eligible, 'Need untouched demo benefit group (or a fresh dedicated stack)';minimum=eligible[0]['minAmount']
 key=str(uuid.uuid4());body={'minAmount':minimum,'codes':['OPS-CODE-'+str(i) for i in range(6)]}
 first=a.req(f'/api/manage/projects/{pid}/rewards/bulk',body,key)
 assert first['assigned']==3,first
 assert a.req(f'/api/manage/projects/{pid}/rewards/bulk',body,key)==first
 check('actual restricted-account Q3 insert/replay',first)
 check('source IC before backup',ic('launch'))
 m.compose('stop','app')
 saved=json.loads(execjob('python3','/workspace/ops/runtime/job.py','backup'))
 assert saved['ok'] and saved['database']=='launch'
 backup='/backup/'+saved['archive']
 m.compose('stop','jobs')
 # Stable source snapshot after stopping all application writers.
 original=snapshot('launch')
 target='launch_restore_'+uuid.uuid4().hex[:8]
 start=time.monotonic()
 result=m.run(['docker','exec','-e','DB_HOST=127.0.0.1','-e','DB_USER=launch','-e','DB_NAME=launch','dan-launch-d-ops-db-1','bash','/workspace/ops/restore.sh',backup,target])
 check('new DB restore + IC',{'seconds':round(time.monotonic()-start,3),'result':result})
 m.roles(s,target);assert snapshot(target)==original
 check('reapply owner/app/backup/monitor roles; wallets/refunds/request results preserved')
 m.environment(s,db=target);m.compose('up','-d','app','jobs');m.ready()
 b=Api();b.login('s1@dankook.ac.kr')
 assert b.req(f'/api/manage/projects/{pid}/rewards/bulk',body,key)==first
 check('restored app switched and same-key Q3 result replayed',{'target':target,'result':first})
 b.req('/api/me/wallet/charges',{'amount':1000},str(uuid.uuid4()),expected=201)
 check('new financial write through restricted restored app')
 check('restored IC after new write',ic(target));assert snapshot('launch')==original
 check('source database unchanged by restored-app operations')
 check('restored monitoring',json.loads(execjob('python3','/workspace/ops/runtime/job.py','monitor')))
 check('restored backup',json.loads(execjob('python3','/workspace/ops/runtime/job.py','backup')))
 report['result']='passed'
except Exception as e:
 report['result']='failed';report['error']=str(e);raise
finally:
 OUT.parent.mkdir(parents=True,exist_ok=True);OUT.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
