#!/usr/bin/env python3
"""Compare old/new admin list SQL in a disposable PostgreSQL 16 database.

Reuses d-fixture.sql synthetic scales; no production connection or application writes.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import statistics
import subprocess
import tempfile
import time
import uuid

ROOT = Path(__file__).resolve().parents[2]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--output", type=Path)
args = parser.parse_args()
output = args.output or Path(tempfile.mkdtemp(prefix="dan-launch-d-list-"))
output.mkdir(parents=True, exist_ok=True)
if any(output.iterdir()):
    raise SystemExit("Output directory must be empty")
source = ROOT / "backend/src/main/java/kr/ac/dankook/launch/settle/operations/OperationsQueryService.java"
matches = [s.strip() for s in re.findall(r'"""(.*?)"""', source.read_text(), re.S) if "AS settlement_status" in s]
if len(matches) != 1:
    raise SystemExit("Cannot uniquely identify current operations list SQL")
queries = {"before": (ROOT / "backend/src/test/resources/settle/operations-list-before.sql").read_text().strip(),
           "after": matches[0]}
fixture = Path(__file__).with_name("d-fixture.sql")
container = "dan-launch-d-list-" + uuid.uuid4().hex[:10]
started = False


def run(args, **kwargs):
    p = subprocess.run(args, text=True, capture_output=True, **kwargs)
    if p.returncode:
        raise RuntimeError(p.stderr + p.stdout)
    return p.stdout.strip()


def sql(db, statement, variables=()):
    return run(["docker", "exec", "-i", container, "psql", "-U", "launch", "-d", db,
                "-XAtq", "-v", "ON_ERROR_STOP=1", *variables], input=statement)


def bound(query, page, size):
    return query.replace(":size", str(size)).replace(":offset", str(page*size))


def result(db, query):
    # Explicit aggregate ordering preserves row-order comparison, including equal timestamps.
    return json.loads(sql(db, "SELECT COALESCE(jsonb_agg(to_jsonb(q) ORDER BY judged_at DESC,project_id DESC),'[]') FROM (\n" + query + "\n) q;"))


def explain(db, query):
    return json.loads(sql(db, "BEGIN READ ONLY; SET LOCAL statement_timeout='30s'; EXPLAIN (ANALYZE,BUFFERS,FORMAT JSON)\n" + query + "; ROLLBACK;"))[0]


def summaries(plans):
    rep = sorted(plans, key=lambda p: p["Execution Time"])[len(plans)//2]
    times = [p["Execution Time"] for p in plans]
    return {"execution_ms": times, "median_ms": statistics.median(times), "min_ms": min(times),
            "max_ms": max(times), "representative_plan": rep}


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
    migrations = sorted((ROOT / "backend/src/main/resources/db/migration").glob("V*.sql"), key=lambda p: int(p.name.split('__')[0][1:]))
    report = {"base_commit": run(["git", "rev-parse", "HEAD"], cwd=ROOT),
              "measured_at_utc": time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
              "postgres": sql("launch", "SELECT version();"),
              "settings": json.loads(sql("launch", "SELECT json_object_agg(name,setting) FROM pg_settings WHERE name IN ('block_size','shared_buffers','work_mem','random_page_cost','effective_cache_size','default_statistics_target');")),
              "fixture_sha256": hashlib.sha256(fixture.read_bytes()).hexdigest(),
              "source_sha256": hashlib.sha256(source.read_bytes()).hexdigest(),
              "queries": queries, "scenarios": {},
              "scope": "Synthetic SQL-only data; VACUUM then warm-cache alternating before/after samples; no API latency, financial flow or SLA claim."}
    for scale in (1, 2, 4):
        db = f"list_{scale}"
        run(["docker", "exec", container, "createdb", "-U", "launch", "-T", "template0", db])
        for migration in migrations:
            sql(db, migration.read_text())
        empty = {name: result(db, bound(q, 0, 20)) for name, q in queries.items()}
        if empty != {"before": [], "after": []}:
            raise AssertionError("Empty database differs")
        sql(db, fixture.read_text(), ("-v", f"scale={scale}"))
        total = int(sql(db, "SELECT count(*) FROM project WHERE judged_at IS NOT NULL;"))
        cases = sorted({(page, size) for size in (1, 7, 20, 100)
                        for page in (0, (total-1)//size//2, (total-1)//size, (total+size-1)//size)})
        checks = []
        for page, size in cases:
            old = result(db, bound(queries["before"], page, size))
            new = result(db, bound(queries["after"], page, size))
            if old != new:
                raise AssertionError((scale, page, size, "DTO/order mismatch"))
            checks.append({"page": page, "size": size, "rows": len(new), "equal": True})
        measurements = {}
        for page, size in [(0,20), ((total-1)//20//2,20), ((total-1)//20,20), (0,100)]:
            plans = {name: [] for name in queries}
            for repeat in range(6):
                # Alternate order to reduce always-running-after cache advantage.
                for name in (list(queries) if repeat%2 == 0 else list(reversed(queries))):
                    plan = explain(db, bound(queries[name],page,size))
                    if repeat:  # discard pair 0 as warmup
                        plans[name].append(plan)
            measurements[f"page_{page}_size_{size}"] = {n: summaries(p) for n,p in plans.items()}
        report["scenarios"][db] = {"scale": scale, "judged_projects": total, "empty_equal": True,
                                   "equivalence": checks, "measurements": measurements}
        first = measurements['page_0_size_20']
        print(f"PASS scale={scale}, {len(checks)} page comparisons: first-page median {first['before']['median_ms']} -> {first['after']['median_ms']} ms", flush=True)
    (output / "d-operations-list-measurement.json").write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    print(f"Evidence: {output.resolve()}", flush=True)
finally:
    if started:
        subprocess.run(["docker", "stop", container],capture_output=True)
