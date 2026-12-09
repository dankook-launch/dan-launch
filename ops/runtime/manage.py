#!/usr/bin/env python3
"""Dedicated LOCAL operations stack only; no remote host or existing DB override."""
import argparse,json,os,secrets,subprocess,time,urllib.request,urllib.error
from pathlib import Path
ROOT=Path(__file__).resolve().parents[2];CONFIG=ROOT/'.d-ops.local'
PROJECT='dan-launch-d-ops'
def run(cmd,**kw):
 r=subprocess.run(cmd,capture_output=True,text=True,**kw)
 if r.returncode:raise RuntimeError(r.stderr+r.stdout)
 return r.stdout.strip()
def config():
 CONFIG.mkdir(mode=0o700,exist_ok=True)
 p=CONFIG/'secrets.json'
 if not p.exists():
  p.write_text(json.dumps({k:secrets.token_urlsafe(24) for k in ('db','owner','app','backup','monitor')}));p.chmod(0o600)
 s=json.loads(p.read_text())
 for role in ['backup','monitor']:
  p=CONFIG/(role+'.pgpass');p.write_text(f'db:5432:*:launch_{role}:{s[role]}\n');p.chmod(0o600)
 return s
def environment(s,bootstrap=False,db='launch'):
 vals={'DB_ADMIN_PASSWORD':s['db'],'APP_PASSWORD':s['db'] if bootstrap else s['app'],'OWNER_PASSWORD':s['db'] if bootstrap else s['owner'],'APP_USER':'launch' if bootstrap else 'launch_app','OWNER_USER':'launch' if bootstrap else 'launch_owner','ADMIN_PASSWORD':'admin1234!','APP_DB':db,'SCHEDULER_ENABLED':'false' if bootstrap else 'true'}
 p=CONFIG/'compose.env';p.write_text(''.join(f'{k}={v}\n' for k,v in vals.items()));p.chmod(0o600)
def compose(*args):return run(['docker','compose','--env-file',str(CONFIG/'compose.env'),'-p',PROJECT,'-f',str(ROOT/'ops/runtime/compose.yml'),*args],cwd=ROOT)
def sql(statement,db='launch'):
 return run(['docker','exec','-i',PROJECT+'-db-1','psql','-XAtq','-U','launch','-d',db,'-v','ON_ERROR_STOP=1'],input=statement)
def roles(s,db):
 run(['docker','exec','-i',PROJECT+'-db-1','sh','-c','umask 077; cat > /root/.pgpass'],input=f"127.0.0.1:5432:*:launch:{s['db']}\n")
 # Supply psql variables through stdin; never print secrets/argv.
 text=''.join(f"\\set {k}_password '{s[k]}'\n" for k in ['owner','app','backup','monitor'])
 sql(text+(ROOT/'ops/db-roles.sql').read_text()+(ROOT/'ops/runtime/roles.sql').read_text()+(ROOT/'ops/verify-db-roles.sql').read_text(),db)
def ready(seed=False):
 for _ in range(120):
  try:
   with urllib.request.urlopen('http://127.0.0.1:18081/api/projects',timeout=2) as r:
    if r.status==200 and (not seed or 'Demo seed completed' in compose('logs','--no-color','app')):return
  except (OSError,urllib.error.URLError):pass
  time.sleep(1)
 raise RuntimeError('App readiness timeout; inspect compose logs')
def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('action',choices=['up','stop','status']);a=p.parse_args()
 s=config()
 if a.action=='up':
  if (CONFIG/'initialized').exists():
   compose('up','-d');ready();print('Existing local DB preserved: http://localhost:18081');return
  # Do not bootstrap over a pre-existing volume after an interrupted run without inspection.
  existing=run(['docker','volume','ls','--filter',f'name={PROJECT}_db','--format','{{.Name}}'])
  if existing:raise SystemExit('Existing uninitialized volume found; inspect it, no automatic reset/bootstrap')
  environment(s,True);print(compose('up','-d','--build','db','app'),flush=True);ready(True)
  compose('stop','app');roles(s,'launch');environment(s)
  print(compose('up','-d','--build','app','jobs'),flush=True);ready()
  (CONFIG/'initialized').write_text('Local runtime, restricted app; schema/bootstrap used administrator once.\n')
  print('http://localhost:18081 — launch_app runtime / launch_owner migrations / backup & monitor roles',flush=True)
 elif a.action=='stop':print(compose('stop'))
 else:print(compose('ps'))
if __name__=='__main__':main()
