#!/usr/bin/env python3
"""Cron job, aggregate-only metrics, atomic status and explicit failure exit."""
import datetime,json,os,subprocess,sys,time
from pathlib import Path
mode=sys.argv[1]
if mode not in ('backup','monitor'):raise SystemExit('backup or monitor required')
db=Path('/run/launch-database').read_text().strip()
now=datetime.datetime.now(datetime.timezone.utc)
result={'at':now.isoformat(),'database':db,'job':mode,'ok':False}
started=time.monotonic()
env=dict(os.environ,DB_HOST='db',DB_PORT='5432',DB_NAME=db,DB_USER='launch_backup' if mode=='backup' else 'launch_monitor',PGPASSFILE='/config/backup.pgpass' if mode=='backup' else '/config/monitor.pgpass',BACKUP_DIR='/backup')
try:
 if mode=='backup':
  r=subprocess.run(['bash','/workspace/ops/backup.sh'],env=env,capture_output=True,text=True,check=True)
  archive=Path(r.stdout.strip().splitlines()[-1]);result.update(archive=archive.name,bytes=archive.stat().st_size)
 else:
  sql="""SELECT json_build_object(
    'server_at',clock_timestamp(),
    'refund_pending',(SELECT count(*) FROM refund WHERE status='PENDING'),
    'refund_failed',(SELECT count(*) FROM refund WHERE status='FAILED'),
    'settlement_pending',(SELECT count(*) FROM settlement WHERE status='PENDING'),
    'settlement_failed',(SELECT count(*) FROM settlement WHERE status='FAILED'),
    'overdue_projects',(SELECT count(*) FROM project WHERE status='ONGOING' AND end_at<clock_timestamp()),
    'oldest_overdue_seconds',(SELECT COALESCE(max(extract(epoch FROM clock_timestamp()-end_at)),0) FROM project WHERE status='ONGOING' AND end_at<clock_timestamp()),
    'lock_waiters',(SELECT count(*) FROM pg_stat_activity WHERE datname=current_database() AND cardinality(pg_blocking_pids(pid))>0),
    'statements_calls',(SELECT COALESCE(sum(calls),0) FROM pg_stat_statements WHERE dbid=(SELECT oid FROM pg_database WHERE datname=current_database())),
    'statements_total_ms',(SELECT COALESCE(sum(total_exec_time),0) FROM pg_stat_statements WHERE dbid=(SELECT oid FROM pg_database WHERE datname=current_database())))"""
  r=subprocess.run(['psql','-XAtq','-h','db','-U','launch_monitor','-d',db,'-v','ON_ERROR_STOP=1','-c',sql],env=env,capture_output=True,text=True,check=True)
  result['metrics']=json.loads(r.stdout)
  previous=Path('/metrics/backup-latest.json')
  last=json.loads(previous.read_text()) if previous.exists() else {}
  archive=Path('/backup')/Path(last.get('archive','missing')).name
  result['backup_age_seconds']=time.time()-archive.stat().st_mtime if last.get('ok') and last.get('database')==db and archive.is_file() else None
  result['alerts']=[k for k in ('refund_failed','settlement_failed','lock_waiters') if result['metrics'][k]>0]
  if result['metrics']['oldest_overdue_seconds']>120:result['alerts'].append('closing_overdue_120s')
  if result['backup_age_seconds'] is None or result['backup_age_seconds']>90000:result['alerts'].append('backup_missing_or_older_than_25h')
 result['ok']=True
except subprocess.CalledProcessError as e:
 # Credentials come from 0600 pgpass files, not argv or logs.
 result['error']=e.stderr[-2000:]
except Exception as e:result['error']=str(e)
result['elapsed_seconds']=round(time.monotonic()-started,3)
out=Path('/metrics');out.mkdir(exist_ok=True)
tmp=out/(mode+'.tmp');tmp.write_text(json.dumps(result,ensure_ascii=False)+'\n');tmp.replace(out/(mode+'-latest.json'))
# UTC daily files; retain 14 days of monitoring, independent of backup retention.
with (out/(now.strftime('%Y%m%d')+'.jsonl')).open('a') as f:f.write(json.dumps(result,ensure_ascii=False)+'\n')
for p in out.glob('????????.jsonl'):
 if time.time()-p.stat().st_mtime>14*86400:p.unlink()
print(json.dumps(result,ensure_ascii=False),flush=True)
raise SystemExit(0 if result['ok'] else 1)
