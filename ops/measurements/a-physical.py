"""Measure A in a NEW disposable PG16 container; never target an existing DB."""
import argparse, hashlib, json, math, statistics, subprocess, time, uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
TABLES = {'member': (5000,1500), 'team': (300,100), 'team_member': (1200,400),
          'project': (200,200), 'review': (260,260), 'notice': (600,600)}
QUERIES = {
 'active_member': "SELECT role FROM team_member WHERE team_id=1 AND member_id=1 AND status='ACTIVE'",
 'current_leader': "SELECT member_id FROM team_member WHERE team_id=1 AND role='LEADER' AND status='ACTIVE'",
 'my_teams': "SELECT team_id FROM team_member WHERE member_id=1 AND status='ACTIVE'",
 'team_projects': "SELECT * FROM project WHERE team_id=1 ORDER BY project_id DESC",
 'start_candidates': "SELECT project_id FROM project WHERE status='APPROVED' AND start_at<=clock_timestamp() ORDER BY start_at,project_id LIMIT 100",
 'pending_project': "SELECT review_round FROM review WHERE project_id=1 AND decision IS NULL FOR UPDATE",
 'pending_list': "SELECT project_id,review_round,project_name,team_name,requester_name,requested_at FROM v_review_pending ORDER BY requested_at,project_id",
 'notices': "SELECT n.notice_id,n.title,n.body,n.created_at,m.name FROM notice n JOIN member m ON m.member_id=n.author_id WHERE n.project_id=1 ORDER BY n.created_at DESC,n.notice_id DESC"
}

def run(cmd, **kwargs):
    p = subprocess.run(cmd, text=True, encoding='utf-8', capture_output=True, **kwargs)
    if p.returncode: raise RuntimeError(p.stderr+p.stdout)
    return p.stdout.strip()

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    args=parser.parse_args()
    args.output.mkdir(parents=True,exist_ok=True)
    target=args.output/'a-physical-measurement.json'
    if target.exists(): raise SystemExit('Evidence exists; use a new output directory')
    container='dan-launch-a-physical-'+uuid.uuid4().hex[:10]
    def sql(db,s):
        return run(['docker','exec','-i',container,'psql','-U','launch','-d',db,'-XAtq','-v','ON_ERROR_STOP=1'],input=s)
    def js(db,s): return json.loads(sql(db,s))
    def nodes(p): return [p]+[n for c in p.get('Plans',[]) for n in nodes(c)]
    started=False
    try:
        run(['docker','run','--rm','-d','--name',container,'-e','POSTGRES_USER=launch','-e','POSTGRES_PASSWORD=measurement-only','-e','TZ=Asia/Seoul','postgres:16'])
        started=True
        for _ in range(100):
            p=subprocess.run(['docker','exec',container,'pg_isready','-h','127.0.0.1','-U','launch'],capture_output=True)
            if not p.returncode: break
            time.sleep(.1)
        else: raise RuntimeError('Postgres readiness timeout')
        migrations=sorted((ROOT/'backend/src/main/resources/db/migration').glob('V*.sql'),key=lambda p:int(p.name.split('__')[0][1:]))
        fixture=Path(__file__).with_name('a-fixture.sql')
        report={'base_commit':run(['git','rev-parse','HEAD'],cwd=ROOT), 'measured_at_utc':time.strftime('%Y-%m-%dT%H:%M:%SZ',time.gmtime()),
          'postgres':sql('launch','SELECT version();'), 'settings':js('launch',"SELECT json_object_agg(name,setting) FROM pg_settings WHERE name IN ('block_size','server_encoding','TimeZone','shared_buffers','work_mem','random_page_cost','seq_page_cost','default_statistics_target');"),
          'migrations':{p.name:hashlib.sha256(p.read_bytes()).hexdigest() for p in migrations},'fixture_sha256':hashlib.sha256(fixture.read_bytes()).hexdigest(),
          'scope':'A synthetic sizing only; fresh load then VACUUM ANALYZE; no financial/IC validity claimed. Five sequential warm-cache plan samples; default planner, not a load test.', 'queries':QUERIES,'scenarios':{}}
        for year in (0,1,3):
            db=f'a_year_{year}'
            run(['docker','exec',container,'createdb','-U','launch','-T','template0',db])
            for p in migrations: sql(db,p.read_text(encoding='utf-8'))
            sql(db,fixture.read_text(encoding='utf-8').replace(':year',str(year)))
            tables={}
            for t,(initial,growth) in TABLES.items():
                stats=js(db,f"SELECT json_build_object('rows',count(*),'avg_row_bytes',avg(pg_column_size(t)),'heap_bytes',pg_relation_size('{t}'),'table_bytes',pg_table_size('{t}'),'indexes_bytes',pg_indexes_size('{t}'),'total_bytes',pg_total_relation_size('{t}')) FROM {t} t;")
                assert stats['rows']==initial+growth*year
                assert stats['total_bytes']==stats['table_bytes']+stats['indexes_bytes']
                stats['columns']=js(db,f"SELECT json_agg(x ORDER BY position) FROM (SELECT a.attnum AS position,a.attname AS name,format_type(a.atttypid,a.atttypmod) AS type,a.attnotnull AS not_null,a.attidentity AS identity,pg_get_expr(d.adbin,d.adrelid) AS default_value FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum WHERE a.attrelid='{t}'::regclass AND a.attnum>0 AND NOT a.attisdropped) x;")
                for c in stats['columns']:
                    c.update(js(db,f"SELECT json_build_object('avg_stored_bytes',avg(coalesce(pg_column_size({c['name']}),0)),'null_fraction',avg(({c['name']} IS NULL)::int)) FROM {t};"))
                stats['fillfactor']=80 if t=='project' else 100
                row=math.ceil((24+sum(c['avg_stored_bytes'] for c in stats['columns']))/8)*8
                per=math.floor(8168*(stats['fillfactor']/100)/(row+4))
                stats.update(model_row_bytes=row,model_rows_per_page=per,model_heap_bytes=math.ceil(stats['rows']/per)*8192)
                stats['indexes']=js(db,f"SELECT json_agg(x) FROM (SELECT indexname,indexdef,pg_relation_size(indexname::regclass) AS bytes FROM pg_indexes WHERE schemaname='public' AND tablename='{t}' ORDER BY indexname) x;")
                tables[t]=stats
            plans={}
            for name,q in QUERIES.items():
                samples=[js(db,'BEGIN; EXPLAIN (ANALYZE,BUFFERS,FORMAT JSON) '+q+'; ROLLBACK;')[0] for _ in range(5)]
                rep=sorted(samples,key=lambda x:x['Execution Time'])[2]
                plans[name]={'execution_ms':[x['Execution Time'] for x in samples], 'median_ms':statistics.median(x['Execution Time'] for x in samples),'indexes':sorted({n['Index Name'] for n in nodes(rep['Plan']) if 'Index Name' in n}),'representative_plan':rep}
            report['scenarios'][str(year)]={'tables':tables,'queries':plans,'total_bytes':sum(t['total_bytes'] for t in tables.values())}
            print(f'PASS year={year}: six exact counts, eight plans x5',flush=True)
        target.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
        print(target,flush=True)
    finally:
        if started: subprocess.run(['docker','stop',container],capture_output=True)

if __name__=='__main__': main()
