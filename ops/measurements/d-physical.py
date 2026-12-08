#!/usr/bin/env python3
"""Reproducible D physical measurements; ONLY a new disposable PostgreSQL container.

No app/services run. Synthetic SQL is not a financial fixture or operational demo.
Output defaults to a temporary directory; optional --output stores reviewable evidence.
"""
import argparse
import hashlib
import json
import math
from pathlib import Path
import re
import statistics
import subprocess
import tempfile
import time
import uuid

ROOT = Path(__file__).resolve().parents[2]
TABLES = {"job": 500, "refund": 3500, "settlement": 130, "settlement_item": 10400,
          "delivery": 20000, "email_log": 21000}
BASE = ROOT / "backend/src/main/java/kr/ac/dankook/launch/settle"
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--output", type=Path)
args = parser.parse_args()
out = args.output or Path(tempfile.mkdtemp(prefix="dan-launch-d-physical-"))
out.mkdir(parents=True, exist_ok=True)
if any(out.iterdir()):
    raise SystemExit("Output directory must be empty to preserve earlier evidence")
container = "dan-launch-d-physical-" + uuid.uuid4().hex[:10]
started = False


def run(command, **kwargs):
    p = subprocess.run(command, text=True, capture_output=True, **kwargs)
    if p.returncode:
        raise RuntimeError(p.stderr + p.stdout)
    return p.stdout.strip()


def sql(db, statement, variables=()):
    return run(["docker", "exec", "-i", container, "psql", "-U", "launch", "-d", db,
                "-XAtq", "-v", "ON_ERROR_STOP=1", *variables], input=statement)


def js(db, query):
    return json.loads(sql(db, query))


def extracted(file, needle, values):
    """Read the actual Java JDBC SQL. Fail if source changes ambiguously."""
    source = (BASE / file).read_text()
    candidates = re.findall(r'"""(.*?)"""', source, re.S)
    candidates += re.findall(r'"([^"\n]+)"', re.sub(r'""".*?"""', '', source, flags=re.S))
    matches = [s.strip() for s in candidates if needle in s]
    if len(matches) != 1:
        raise ValueError((file, needle, len(matches)))
    query = matches[0]
    for key, value in values.items():
        query = re.sub(r':' + key + r'\b', str(value), query)
    if re.search(r':[A-Za-z]', query):
        raise ValueError("Unbound SQL parameter")
    return {"source": str((BASE / file).relative_to(ROOT)), "kind": "implemented JDBC SQL", "sql": query}


queries = {
    "closing_candidates": extracted("closing/ClosingRepository.java", "ORDER BY end_at, project_id", {}),
    "paid_amount": extracted("closing/ClosingRepository.java", "SELECT COALESCE(SUM(amount)", {"id": 1}),
    "refund_projects": extracted("refund/RefundBatchRepository.java", "SELECT DISTINCT pl.project_id", {}),
    "refund_targets": extracted("refund/RefundBatchRepository.java", "SELECT r.refund_id FROM", {"id": 131, "includeFailed": "true"}),
    "settlement_pending": extracted("settlement/SettlementRepository.java", "ORDER BY settlement_id LIMIT 50", {}),
    "settlement_items": extracted("settlement/SettlementRepository.java", "SELECT COALESCE(SUM(i.included_amount)", {"id": 1, "project": 1, "gross": 160000}),
    "operations_list": extracted("operations/OperationsQueryService.java", "AS settlement_status", {"size": 20, "offset": 0}),
    "project_jobs": extracted("operations/OperationsQueryService.java", "SELECT * FROM job WHERE", {"id": 1}),
    "team_settlement": extracted("settlement/TeamSettlementQueryService.java", "SELECT s.*,m.name AS recipient_name", {"id": 1}),
    "delivery_group_design": {"source": "D.9 ix_delivery_group_status design", "kind": "design-only; rewards not implemented",
        "sql": "SELECT delivery_id,pledge_id,code_url,status FROM delivery WHERE project_id=7 AND min_amount=1000 AND status='FAILED' ORDER BY delivery_id"},
    "email_history_design": {"source": "D.9 email_log PK design", "kind": "design-only; rewards not implemented",
        "sql": "SELECT * FROM email_log WHERE delivery_id=1 ORDER BY attempt_no"},
}


def explain(db, query, dropped=None):
    prefix = "BEGIN; SET LOCAL statement_timeout='30s';"
    if dropped:
        prefix += f"DROP INDEX {dropped};"
    # Read-only SELECTs only; rollback also restores a comparison index.
    return js(db, prefix + "EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) " + query + "; ROLLBACK;")[0]


def nodes(plan):
    return [plan] + [n for child in plan.get("Plans", []) for n in nodes(child)]


def sample(db, query, dropped=None):
    plans = [explain(db, query, dropped) for _ in range(5)]
    representative = sorted(plans, key=lambda p: p["Execution Time"])[2]
    ns = nodes(representative["Plan"])
    return {"execution_ms": [p["Execution Time"] for p in plans],
            "median_ms": statistics.median(p["Execution Time"] for p in plans),
            "min_ms": min(p["Execution Time"] for p in plans),
            "max_ms": max(p["Execution Time"] for p in plans),
            "rows": representative["Plan"]["Actual Rows"],
            "indexes": sorted({n["Index Name"] for n in ns if "Index Name" in n}),
            "node_types": sorted({n["Node Type"] for n in ns}),
            "representative_plan": representative}


def table_data(db, table):
    stats = js(db, f"""SELECT json_build_object('rows',COUNT(*),'avg_row_bytes',AVG(pg_column_size(t)),
      'heap_bytes',pg_relation_size('{table}'),'table_bytes',pg_table_size('{table}'),
      'indexes_bytes',pg_indexes_size('{table}'),'total_bytes',pg_total_relation_size('{table}')) FROM {table} t;""")
    columns = js(db, f"""SELECT json_agg(x ORDER BY position) FROM (
      SELECT a.attnum AS position,a.attname AS name,format_type(a.atttypid,a.atttypmod) AS type,
      a.attnotnull AS not_null,a.attidentity AS identity,pg_get_expr(d.adbin,d.adrelid) AS default_value
      FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum
      WHERE a.attrelid='{table}'::regclass AND a.attnum>0 AND NOT a.attisdropped) x;""")
    for c in columns:
        c["avg_stored_bytes"] = float(sql(db, f"SELECT AVG(COALESCE(pg_column_size({c['name']}),0)) FROM {table};"))
        c["null_fraction"] = float(sql(db, f"SELECT AVG(({c['name']} IS NULL)::int) FROM {table};"))
    constraints = js(db, f"""SELECT json_agg(x ORDER BY name) FROM (
      SELECT conname AS name,pg_get_constraintdef(oid) AS definition FROM pg_constraint
      WHERE conrelid='{table}'::regclass) x;""")
    indexes = js(db, f"""SELECT json_agg(x ORDER BY name) FROM (
      SELECT c.relname AS name,pg_get_indexdef(i.indexrelid) AS definition,
      pg_relation_size(i.indexrelid) AS bytes,pg_get_expr(i.indpred,i.indrelid) AS predicate
      FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid WHERE i.indrelid='{table}'::regclass) x;""")
    for idx in indexes:
        idx["target_rows"] = int(sql(db, f"SELECT COUNT(*) FROM {table}" + (" WHERE " + idx["predicate"] if idx["predicate"] else "") + ";"))
    # Calibrated compact estimate, not independent prediction: ignores inter-column padding/NULL bitmap variability.
    row_model = math.ceil((24 + sum(c["avg_stored_bytes"] for c in columns)) / 8) * 8
    per_page = math.floor((8192 - 24) / (row_model + 4))
    stats.update(columns=columns, constraints=constraints, indexes=indexes,
                 model_row_bytes=row_model, model_rows_per_page=per_page,
                 model_heap_bytes=math.ceil(stats["rows"] / per_page)*8192)
    if stats["table_bytes"] + stats["indexes_bytes"] != stats["total_bytes"]:
        raise AssertionError("Size double-counting or concurrent mutation")
    return stats


try:
    run(["docker", "run", "--rm", "-d", "--name", container, "-e", "POSTGRES_USER=launch",
         "-e", "POSTGRES_PASSWORD=measurement-only", "postgres:16"])
    started = True
    for _ in range(100):
        p = subprocess.run(["docker", "exec", container, "pg_isready", "-h", "127.0.0.1", "-U", "launch"], capture_output=True)
        if p.returncode == 0:
            break
        time.sleep(0.1)
    else:
        raise RuntimeError("PostgreSQL readiness timeout")
    migrations = sorted((ROOT / "backend/src/main/resources/db/migration").glob("V*.sql"),
                        key=lambda p: int(p.name.split('__')[0][1:]))
    fixture = Path(__file__).with_name("d-fixture.sql")
    report = {"base_commit": run(["git", "rev-parse", "HEAD"], cwd=ROOT),
              "measured_at_utc": time.strftime('%Y-%m-%dT%H:%M:%SZ',time.gmtime()),
              "postgres": sql("launch", "SELECT version();"),
              "settings": js("launch", "SELECT json_object_agg(name,setting) FROM pg_settings WHERE name IN ('block_size','shared_buffers','work_mem','random_page_cost','seq_page_cost','effective_cache_size','default_statistics_target','max_parallel_workers_per_gather');"),
              "migrations": {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in migrations},
              "fixture_sha256": hashlib.sha256(fixture.read_bytes()).hexdigest(),
              "scope": "Synthetic physical measurement; no app or financial flows; no IC pass claimed. Warm-cache sequential 5 runs, default planner settings; no production SLA.",
              "queries": queries, "scenarios": {}}
    for scale in (1, 2, 4):
        db = f"physical_{scale}"
        run(["docker", "exec", container, "createdb", "-U", "launch", "-T", "template0", db])
        for path in migrations:
            sql(db, path.read_text())
        sql(db, fixture.read_text(), ("-v", f"scale={scale}"))
        tables = {t: table_data(db, t) for t in TABLES}
        if any(tables[t]["rows"] != TABLES[t]*scale for t in TABLES):
            raise AssertionError("D row counts differ from common 14.1")
        measurements = {name: sample(db, q["sql"]) for name, q in queries.items()}
        comparisons = {q: {"index_removed": idx, "result": sample(db, queries[q]["sql"], idx)}
                       for q, idx in {"refund_projects": "ix_refund_open", "project_jobs": "ix_job_project_started",
                                      "delivery_group_design": "ix_delivery_group_status"}.items()}
        scenario = {"year": scale-1, "scale": scale, "tables": tables,
                    "d_total_bytes": sum(t["total_bytes"] for t in tables.values()),
                    "queries": measurements, "without_index": comparisons}
        report["scenarios"][db] = scenario
        print(f"PASS year={scale-1}: exact D counts, FK/CHECK active, total={scenario['d_total_bytes']} bytes, 11 plans x5 and 3 comparisons x5", flush=True)
    (out / "d-physical-measurement.json").write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    print(f"Evidence: {out.resolve()}", flush=True)
finally:
    if started:
        subprocess.run(["docker", "stop", container], capture_output=True)
