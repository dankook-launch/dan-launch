#!/usr/bin/env python3
"""Disposable PostgreSQL16 + real app rehearsal. No production database is touched.

Build backend/bootJar first. Requires Docker, Python3 and JAVA_HOME (Java21).
Actual A membership/delegation is restored and used for settlement payout.
Project closing metadata is test-only SQL; this is not the complete project workflow.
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
VOLUME = CONTAINER + "-archives"
app = None
started = False
log_file = None
results = {"fixture": "real A teams/membership/delegation + SQL project/closing metadata + real B/C/D financial APIs", "checks": []}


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
    team = api.request("/api/teams", {"name": "A restore integration"})["teamId"]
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
             "-v", f"{ROOT}:/workspace:ro", "-v", f"{VOLUME}:/backup",
             "-p", "127.0.0.1::5432", "postgres:16"])
    started = True
    db_port = int(command(["docker", "port", CONTAINER, "5432/tcp"]).stdout.strip().split(":")[-1])
    for _ in range(100):
        ready = subprocess.run(["docker", "exec", CONTAINER, "pg_isready", "-h", "127.0.0.1", "-U", "launch"], capture_output=True)
        if ready.returncode == 0:
            break
        time.sleep(0.1)
    else:
        raise RuntimeError("Database readiness timeout")
    results["postgres"] = sql("SHOW server_version;")
    api = start_app("launch", db_port)
    admin_id = api.request("/api/auth/me")["memberId"]
    successor_email = "restore-" + uuid.uuid4().hex + "@test.local"
    guest = Api(api.base)
    guest.request("/api/auth/me", expected=401)
    successor_id = guest.request("/api/auth/signup", {
        "email": successor_email, "password": "password123!", "passwordConfirm": "password123!",
        "name": "Restored successor", "agreePrivacy": True, "agreeThirdParty": True,
    })["memberId"]
    api.request("/api/me/wallet/charges", {"amount": 20000})
    failed = make_project(100000)
    for _ in range(3):
        api.request(f"/api/projects/{failed}/pledges", {"amount": 5000, "expectedMinAmounts": []})
    # Prepare exact interrupted-job states via fixture SQL; no monetary ledger writes.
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
    success_team = int(sql(f"SELECT team_id FROM project WHERE project_id={succeeded};"))
    api.request(f"/api/teams/{success_team}/members", {"email": successor_email})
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

    # Linux volume preserves POSIX permissions even on Docker Desktop/Windows.
    old = "/backup/launch_20000101T000000Z_ABCDEF.dump"
    unrelated = "/backup/keep-me.dump"
    command(["docker", "exec", CONTAINER, "touch", "-d", "16 days ago", old, unrelated])
    operation("backup.sh", expected=1, port=1)
    command(["docker", "exec", CONTAINER, "test", "-f", old])
    command(["docker", "exec", CONTAINER, "test", "-f", unrelated])
    assert not command(["docker", "exec", CONTAINER, "find", "/backup", "-name", ".launch_*"]).stdout.strip()
    check("backup connection failure preserves previous archives and removes unfinished file")
    start = time.perf_counter()
    archive = operation("backup.sh").stdout.strip()
    results["backup_seconds"] = round(time.perf_counter() - start, 3)
    results["archive_bytes"] = int(command(["docker", "exec", CONTAINER, "stat", "-c", "%s", archive]).stdout)
    assert command(["docker", "exec", CONTAINER, "stat", "-c", "%a", archive]).stdout.strip() == "600"
    command(["docker", "exec", CONTAINER, "test", "!", "-e", old])
    command(["docker", "exec", CONTAINER, "test", "-f", unrelated])
    check("custom archive published with 0600 permissions; 14-day cleanup excludes unrelated files")
    second = operation("backup.sh").stdout.strip()
    assert second != archive
    command(["docker", "exec", CONTAINER, "test", "-f", archive])
    check("same-day backups have distinct filenames")
    operation("restore.sh", archive, "launch", expected=1)
    assert sql("SELECT status,COUNT(*) FROM refund GROUP BY status ORDER BY status;") == source_state
    check("source database restore is refused without changes")
    bad = DIRECTORY / "bad.dump"
    bad.write_text("not a PostgreSQL archive")
    command(["docker", "cp", str(bad), f"{CONTAINER}:/backup/bad.dump"])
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
    assert sql("SELECT status FROM settlement;", "launch_restore") == "PENDING"
    # Change the restored team's leader using A's actual session/CSRF-protected API.
    api.request(f"/api/teams/{success_team}/leader", {"memberId": successor_id})
    api.request(f"/api/admin/settlements/{sid}/retry", {})
    assert sql("SELECT status,recipient_member_id FROM settlement;", "launch_restore") == f"PAID|{successor_id}"
    assert sql(f"SELECT balance FROM wallet WHERE member_id={successor_id};", "launch_restore") == "940"
    assert api.request("/api/me/wallet")["balance"] == 19000
    assert sql(f"SELECT balance FROM wallet WHERE project_id={succeeded};", "launch_restore") == "0"
    assert sql("SELECT balance FROM wallet WHERE owner_type='PLATFORM';", "launch_restore") == "60"
    payout_state = sql("SELECT type,COUNT(*),SUM(amount) FROM transfer WHERE type IN ('FEE','PAYOUT') GROUP BY type ORDER BY type;", "launch_restore")
    assert payout_state == "FEE|1|60\nPAYOUT|1|940", payout_state
    api.request(f"/api/admin/settlements/{sid}/retry", {}, expected=409)
    assert sql("SELECT type,COUNT(*),SUM(amount) FROM transfer WHERE type IN ('FEE','PAYOUT') GROUP BY type ORDER BY type;", "launch_restore") == payout_state
    results["restored_settlement"] = {"status": "PAID", "fee": 60, "net": 940, "recipient": "current leader after restored A delegation", "repeat_status": 409}
    check("restored A delegation selects current leader; payout/fee occur once and repeat is rejected")
    charged = api.request("/api/me/wallet/charges", {"amount": 1000})
    assert charged["paymentId"] > max_payment
    check("new payment after restore advances the restored identity sequence")
    results["restored_final_integrity"] = operation("check-integrity.sh", database="launch_restore").stdout.strip()
    assert results["restored_final_integrity"] == results["source_integrity"]
    assert sql("SELECT status,COUNT(*) FROM refund GROUP BY status ORDER BY status;") == source_state
    assert sql(f"SELECT balance FROM wallet WHERE member_id={admin_id};") == "9000"
    assert sql(f"SELECT balance FROM wallet WHERE member_id={successor_id};") == "0"
    assert sql("SELECT status FROM settlement;") == "PENDING"
    assert sql(f"SELECT member_id FROM team_member WHERE team_id={success_team} AND role='LEADER' AND status='ACTIVE';") == str(admin_id)
    check("IC-1..4 remain zero after recovery; source database is unchanged")
    stop_app()
    operation("restore.sh", archive, "launch_restore_check")
    sql(f"UPDATE wallet SET balance=balance+1 WHERE member_id={admin_id};", "launch_restore_check")
    assert "IC-1|1" in operation("check-integrity.sh", database="launch_restore_check", expected=1).stdout
    check("integrity checker exits nonzero for deliberate corruption in a separate test clone")
    results["public_table_counts"] = sql("SELECT COUNT(*) FROM pg_tables WHERE schemaname='public';", "launch_restore")
    results["artifacts"] = str(DIRECTORY)
    (DIRECTORY / "result.json").write_text(json.dumps(results, ensure_ascii=False, indent=2))
    print(json.dumps(results, ensure_ascii=False, indent=2), flush=True)
finally:
    stop_app()
    if started:
        try:
            command(["docker", "cp", f"{CONTAINER}:/backup/.", str(DIRECTORY)])
        finally:
            command(["docker", "stop", CONTAINER])
        # --rm removal can finish shortly after docker stop returns.
        for _ in range(50):
            removed = subprocess.run(["docker", "volume", "rm", VOLUME], capture_output=True, text=True)
            if removed.returncode == 0:
                break
            time.sleep(0.2)
        else:
            raise RuntimeError(f"Archive volume cleanup failed: {removed.stderr}")
