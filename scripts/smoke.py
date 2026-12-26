"""Read-only smoke checks after Docker Compose starts. Run at repo root."""
import json
import subprocess
import time
import urllib.request
import urllib.error
from pathlib import Path

def run(*args):
    return subprocess.check_output(args, text=True, stderr=subprocess.PIPE).strip()

def check_http():
    code = """
import urllib.request,json
for url in ['http://tms-integration:8080/actuator/health',
            'http://ndr-operations:8080/actuator/health',
            'http://localhost:8000/health']:
    with urllib.request.urlopen(url,timeout=5) as r:
        assert json.load(r)['status']=='UP',url
    print('PASS | '+url)
"""
    print(run("docker","compose","exec","-T","ai-intelligence","python","-c",code))
    port = next((line.split("=",1)[1] for line in Path(".env").read_text().splitlines()
                 if line.startswith("PUBLIC_PORT=")), "8088")
    with urllib.request.urlopen(f"http://127.0.0.1:{int(port)}/",timeout=5) as r:
        assert r.status == 200
    print("PASS | React via Kong")
    try:
        urllib.request.urlopen(f"http://127.0.0.1:{int(port)}/api/ops/metrics",timeout=5)
    except urllib.error.HTTPError as error:
        assert error.code == 401, error.code
    else:
        raise AssertionError("Ops metrics allowed without authorization")
    print("PASS | Ops authentication")

for attempt in range(20):
    try:
        check_http()
        break
    except (OSError, subprocess.CalledProcessError, AssertionError):
        if attempt == 19:
            raise
        time.sleep(5)
assert run("docker","compose","exec","-T","redis","redis-cli","PING")=="PONG"
print("PASS | Redis")
print(run("docker","compose","exec","-T","postgres","sh","-c",
    'PGPASSWORD="$POSTGRES_PASSWORD" psql -X -w -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 '
    '-c "SELECT version,success FROM tms.flyway_schema_history ORDER BY installed_rank" '
    '-c "SELECT version,success FROM ndr.flyway_schema_history ORDER BY installed_rank"'))
print("Smoke checks passed; action/evaluation/provider testing is separate.")
