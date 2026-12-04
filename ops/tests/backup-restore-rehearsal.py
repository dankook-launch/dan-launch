#!/usr/bin/env python3
"""Disposable PostgreSQL16 + real app rehearsal. No production database is touched.

Build backend/bootJar first. Requires Docker, Python3 and JAVA_HOME (Java21).
A's missing project workflow is represented by test-only metadata SQL. Money uses real APIs.
"""
import http.cookiejar
import json
import os
from pathlib import Path
import socket
import subprocess
import tempfile
import time
import urllib.error
import urllib.request
import uuid

ROOT = Path(__file__).resolve().parents[2]
JAR = ROOT / "backend/build/libs/dan-launch-0.0.1-SNAPSHOT.jar"
if not JAR.is_file():
    raise SystemExit("Build backend bootJar first")
JAVA = str(Path(os.environ["JAVA_HOME"]) / "bin/java") if "JAVA_HOME" in os.environ else "java"
DIRECTORY = Path(tempfile.mkdtemp(prefix="dan-launch-backup-rehearsal-"))
CONTAINER = "dan-launch-backup-rehearsal-" + uuid.uuid4().hex[:8]
app = None
started = False
log_file = None
results = {"fixture": "isolated SQL metadata + real B/C/D financial APIs", "checks": []}


def command(args, expected=0, **kwargs):
    result = subprocess.run(args, capture_output=True, text=True, **kwargs)
    if expected == 0 and result.returncode != 0:
        raise RuntimeError(result.stderr + result.stdout)
    if expected != 0 and result.returncode == 0:
        raise AssertionError("Expected failure but command succeeded")
    return result


def sql(statement, database="launch", expected=0):
    return command(["docker", "exec", "-i", CONTAINER, "psql", "-U", "launch", "-d", database,
                    "-XAtq", "-v", "ON_ERROR_STOP=1"], expected, input=statement).stdout.strip()


def operation(script, *args, database="launch", expected=0, port=5432):
    return command(["docker", "exec", "-e", "PGPASSWORD=launch", "-e", "DB_HOST=127.0.0.1",
                    "-e", f"DB_PORT={port}", "-e", "DB_USER=launch", "-e", f"DB_NAME={database}",
                    "-e", "BACKUP_DIR=/backup", CONTAINER, "bash", f"/workspace/ops/{script}", *args], expected)


def check(name):
    results["checks"].append(name)
    print("PASS " + name, flush=True)


def stop_app():
    global app, log_file
    if app is not None:
        app.terminate()
        try:
            app.wait(timeout=10)
        except subprocess.TimeoutExpired:
            app.kill()
            app.wait(timeout=5)
        app = None
    if log_file is not None:
        log_file.close()
        log_file = None


def start_app(database, db_port):
    global app, log_file
    with socket.socket() as server:
        server.bind(("127.0.0.1", 0))
        app_port = server.getsockname()[1]
    log_file = (DIRECTORY / f"app-{database}.log").open("w")
    app = subprocess.Popen([JAVA, "-jar", str(JAR), f"--server.port={app_port}",
                            f"--spring.datasource.url=jdbc:postgresql://127.0.0.1:{db_port}/{database}",
                            "--spring.datasource.username=launch", "--spring.datasource.password=launch",
                            "--app.scheduler.enabled=false"], stdout=log_file, stderr=subprocess.STDOUT)
    api = Api(f"http://127.0.0.1:{app_port}")
    deadline = time.monotonic() + 45
    while time.monotonic() < deadline:
        if app.poll() is not None:
            raise RuntimeError(f"App exited; inspect {log_file.name}")
        try:
            api.request("/api/auth/me", expected=401)
            break
        except (urllib.error.URLError, TimeoutError, ConnectionError):
            time.sleep(0.2)
    else:
        raise RuntimeError("App readiness timeout")
    api.request("/api/auth/login", {"email": "admin@dankook.ac.kr", "password": "admin1234!"})
    api.request("/api/auth/me")  # refresh CSRF token after login
    return api


class Api:
    def __init__(self, base):
        self.base = base
        self.cookies = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.cookies))

    def request(self, path, body=None, expected=None):
        headers = {"Content-Type": "application/json", "Idempotency-Key": str(uuid.uuid4())}
        for cookie in self.cookies:
            if cookie.name == "XSRF-TOKEN":
                headers["X-XSRF-TOKEN"] = cookie.value
        request = urllib.request.Request(self.base + path, headers=headers,
                                         data=None if body is None else json.dumps(body).encode())
        try:
            response = self.opener.open(request, timeout=10)
        except urllib.error.HTTPError as error:
            response = error
        with response:
            content = response.read()
            status = response.status
        if expected is None:
            assert 200 <= status < 300, (path, status, content.decode())
        else:
            assert status == expected, (path, status, expected)
        return json.loads(content) if content else None


def make_project(goal):
    team = int(sql("INSERT INTO team(name) VALUES ('D restore fixture') RETURNING team_id;"))
    project = int(sql(f"""
        INSERT INTO project(team_id,name,tagline,category,image_url,video_url,problem_description,
            progress_stage,goal_amount,start_at,end_at,release_due_date,status,benefit_policy)
        VALUES ({team},'D restore fixture','test','DIGITAL','image','video','problem','BETA',{goal},
            clock_timestamp()-interval '1 day',clock_timestamp()+interval '1 day',current_date+30,
            'ONGOING','CUMULATIVE') RETURNING project_id;
        """))
    sql(f"INSERT INTO wallet(owner_type,project_id,balance) VALUES ('PROJECT',{project},0);")
    return project


try:
    command(["docker", "run", "--rm", "-d", "--name", CONTAINER,
             "-e", "POSTGRES_DB=launch", "-e", "POSTGRES_USER=launch", "-e", "POSTGRES_PASSWORD=launch",
             "-v", f"{ROOT}:/workspace:ro", "-v", f"{DIRECTORY}:/backup",
             "-p", "127.0.0.1::5432", "postgres:16"])
    started = True
    db_port = int(command(["docker", "port", CONTAINER, "5432/tcp"]).stdout.strip().split(":")[-1])
    for _ in range(100):
        ready = subprocess.run(["docker", "exec", CONTAINER, "pg_isready", "-U", "launch"], capture_output=True)
        if ready.returncode == 0:
            break
        time.sleep(0.1)
    else:
        raise RuntimeError("Database readiness timeout")
    results["postgres"] = sql("SHOW server_version;")
    api = start_app("launch", db_port)
    api.request("/api/me/wallet/charges", {"amount": 20000})
    failed = make_project(100000)
    for _ in range(3):
        api.request(f"/api/projects/{failed}/pledges", {"amount": 5000, "expectedMinAmounts": []})
    # Only missing A/project/closing metadata is prepared by SQL; no monetary ledger writes.
    sql(f"""BEGIN;
        UPDATE project SET end_at=clock_timestamp()-interval '1 second',status='FAILED',confirmed_amount=15000,
            judged_at=clock_timestamp() WHERE project_id={failed};
        INSERT INTO refund(payment_id,amount,reason,status)
            SELECT pay.payment_id,pay.amount,'FUNDING_FAILED','PENDING' FROM payment pay JOIN pledge pl USING(pledge_id)
            WHERE pl.project_id={failed}; COMMIT;""")
    ids = [int(x) for x in sql("SELECT refund_id FROM refund ORDER BY refund_id;").splitlines()]
    api.request(f"/api/admin/refunds/{ids[0]}/retry", {})
    sql(f"UPDATE refund SET status='FAILED',attempt_count=1,last_error='rehearsal failure' WHERE refund_id={ids[1]};")
    succeeded = make_project(1000)
    api.request(f"/api/projects/{succeeded}/pledges", {"amount": 1000, "expectedMinAmounts": []})
    sql(f"""BEGIN;
        UPDATE project SET end_at=clock_timestamp()-interval '1 second',status='SUCCEEDED',confirmed_amount=1000,
            judged_at=clock_timestamp() WHERE project_id={succeeded};
        INSERT INTO settlement(project_id,gross_amount,fee_rate,fee_amount,net_amount,status)
            VALUES ({succeeded},1000,0.06,60,940,'PENDING');
        INSERT INTO settlement_item(settlement_id,payment_id,included_amount)
            SELECT s.settlement_id,pay.payment_id,pay.amount FROM settlement s JOIN pledge pl USING(project_id)
            JOIN payment pay USING(pledge_id) WHERE s.project_id={succeeded}; COMMIT;""")
    assert api.request("/api/me/wallet")["balance"] == 9000
    results["source_integrity"] = operation("check-integrity.sh").stdout.strip()
    assert results["source_integrity"] == "IC-1|0\nIC-2|0\nIC-3|0\nIC-4|0"
    check("real charge/pledges/refund with DONE+FAILED+PENDING refunds and PENDING settlement")
    source_state = sql("SELECT status,COUNT(*) FROM refund GROUP BY status ORDER BY status;")
    max_payment = int(sql("SELECT MAX(payment_id) FROM payment;"))
    stop_app()

    old = DIRECTORY / "launch_20000101T000000Z_ABCDEF.dump"
    old.write_text("retention fixture")
    unrelated = DIRECTORY / "keep-me.dump"
    unrelated.write_text("unrelated retention fixture")
    for path in (old, unrelated):
        os.utime(path, (time.time() - 16 * 86400,) * 2)
    operation("backup.sh", expected=1, port=1)
    assert old.exists() and unrelated.exists() and not list(DIRECTORY.glob(".launch_*"))
    check("backup connection failure preserves previous archives and removes unfinished file")
    start = time.perf_counter()
    archive = operation("backup.sh").stdout.strip()
    results["backup_seconds"] = round(time.perf_counter() - start, 3)
    local_archive = DIRECTORY / Path(archive).name
    results["archive_bytes"] = local_archive.stat().st_size
    assert local_archive.stat().st_mode & 0o777 == 0o600
    assert not old.exists() and unrelated.exists()
    check("custom archive published with 0600 permissions; 14-day cleanup excludes unrelated files")
    second = operation("backup.sh").stdout.strip()
    assert second != archive and local_archive.exists()
    check("same-day backups have distinct filenames")
    operation("restore.sh", archive, "launch", expected=1)
    assert sql("SELECT status,COUNT(*) FROM refund GROUP BY status ORDER BY status;") == source_state
    check("source database restore is refused without changes")
    bad = DIRECTORY / "bad.dump"
    bad.write_text("not a PostgreSQL archive")
    operation("restore.sh", "/backup/bad.dump", "launch_restore_invalid", expected=1)
    assert sql("SELECT COUNT(*) FROM pg_database WHERE datname='launch_restore_invalid';") == "0"
    check("invalid archive is rejected before creating a database")
    start = time.perf_counter()
    restored = operation("restore.sh", archive, "launch_restore")
    results["restore_and_integrity_seconds"] = round(time.perf_counter() - start, 3)
    results["restore_output"] = restored.stdout.strip()
    assert sql("SELECT status,COUNT(*) FROM refund GROUP BY status ORDER BY status;", "launch_restore") == source_state
    operation("restore.sh", archive, "launch_restore", expected=1)
    assert sql("SELECT status,COUNT(*) FROM refund GROUP BY status ORDER BY status;", "launch_restore") == source_state
    check("restore preserves refund states; existing destination is never overwritten")
    sql("UPDATE transfer SET amount=amount WHERE transfer_id=(SELECT MIN(transfer_id) FROM transfer);", "launch_restore", expected=1)
    check("restored transfer append-only trigger still rejects UPDATE")
    api = start_app("launch_restore", db_port)
    start = time.perf_counter()
    result = api.request(f"/api/admin/operations/projects/{failed}/refunds/retry", {})
    assert result == {"completed": 2, "failed": 0}, result
    assert api.request("/api/me/wallet")["balance"] == 19000
    assert api.request(f"/api/admin/operations/projects/{failed}/refunds/retry", {}) == {"completed": 0, "failed": 0}
    api.request(f"/api/admin/refunds/{ids[0]}/retry", {}, expected=409)
    assert sql("SELECT COUNT(*) FROM transfer WHERE type='REFUND';", "launch_restore") == "3"
    results["resume_refunds_seconds"] = round(time.perf_counter() - start, 3)
    check("restored real app resumes only two open refunds; DONE stays single-payment and retry is idempotent")
    sid = int(sql("SELECT settlement_id FROM settlement;", "launch_restore"))
    api.request(f"/api/admin/settlements/{sid}/retry", {}, expected=503)
    assert sql("SELECT status FROM settlement;", "launch_restore") == "PENDING"
    check("pending settlement preserved; payout remains blocked without A authorization")
    charged = api.request("/api/me/wallet/charges", {"amount": 1000})
    assert charged["paymentId"] > max_payment
    check("new payment after restore advances the restored identity sequence")
    results["restored_final_integrity"] = operation("check-integrity.sh", database="launch_restore").stdout.strip()
    assert results["restored_final_integrity"] == results["source_integrity"]
    assert sql("SELECT status,COUNT(*) FROM refund GROUP BY status ORDER BY status;") == source_state
    assert sql("SELECT balance FROM wallet WHERE owner_type='MEMBER';") == "9000"
    check("IC-1..4 remain zero after recovery; source database is unchanged")
    stop_app()
    operation("restore.sh", archive, "launch_restore_check")
    sql("UPDATE wallet SET balance=balance+1 WHERE owner_type='MEMBER';", "launch_restore_check")
    assert "IC-1|1" in operation("check-integrity.sh", database="launch_restore_check", expected=1).stdout
    check("integrity checker exits nonzero for deliberate corruption in a separate test clone")
    results["public_table_counts"] = sql("SELECT COUNT(*) FROM pg_tables WHERE schemaname='public';", "launch_restore")
    results["artifacts"] = str(DIRECTORY)
    (DIRECTORY / "result.json").write_text(json.dumps(results, ensure_ascii=False, indent=2))
    print(json.dumps(results, ensure_ascii=False, indent=2), flush=True)
finally:
    stop_app()
    if started:
        subprocess.run(["docker", "stop", CONTAINER], capture_output=True)
