"""Read-only verification of the automatic human-review queue. Run after smoke.py."""
import json, subprocess, time, urllib.request, urllib.error
from pathlib import Path

env={}
for line in Path(".env").read_text().splitlines():
    if "=" in line and not line.lstrip().startswith("#"):
        k,v=line.split("=",1);env[k.strip()]=v.strip().strip('"').strip("'")
base=f"http://127.0.0.1:{int(env.get('PUBLIC_PORT','8088'))}"
token=env.get("OPS_TOKEN","")
if not token or token=="replace_me":raise SystemExit("OPS_TOKEN is not configured.")
def queue(auth):
    req=urllib.request.Request(base+"/api/ops/handoffs",headers={"X-Ops-Token":token} if auth else {})
    with urllib.request.urlopen(req,timeout=8) as response:return json.load(response)
try:
    queue(False)
except urllib.error.HTTPError as e:
    assert e.code in (401,403),e.code
else:raise AssertionError("Handoff queue is accessible without authentication")
print("PASS | Handoff queue requires operator authentication")

sql="""
SELECT
 (SELECT count(*) FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id WHERE v.mode='HUMAN' AND c.status='HUMAN_REVIEW'),
 (SELECT count(*) FROM ndr.conversations v WHERE v.mode='AI' AND NOT jsonb_exists(v.state,'pending_action_id') AND EXISTS (SELECT 1 FROM ndr.actions a WHERE a.conversation_id=v.id AND a.action_type<>'opt-out' AND a.status IN ('UNKNOWN','PENDING'))),
 (SELECT count(*) FROM ndr.conversations v JOIN ndr.cases c ON c.id=v.case_id WHERE v.mode='HUMAN' AND c.status='HUMAN_REVIEW' AND NOT EXISTS (SELECT 1 FROM ndr.operator_control o WHERE o.conversation_id=v.id AND o.paused) AND EXISTS (SELECT 1 FROM ndr.timeline t WHERE t.case_id=c.id AND t.kind='HUMAN_HANDOFF'))
"""
def counts():
    raw=subprocess.check_output(["docker","compose","exec","-T","postgres","sh","-c",
        'PGPASSWORD="$POSTGRES_PASSWORD" psql -X -w -U "$POSTGRES_USER" -d "$POSTGRES_DB" -At -v ON_ERROR_STOP=1 -c "$1"',"sh",sql],text=True,stderr=subprocess.PIPE).strip()
    return tuple(map(int,raw.split("|")))
for attempt in range(19):
    total,unknown_ai,unpaused=counts()
    if unknown_ai==0:break
    if attempt==18:raise AssertionError("Unconfirmed actions are still in AI mode; inspect NDR worker logs")
    time.sleep(5)
assert unpaused==0,"A human-review case is not paused"
response=queue(True)
assert isinstance(response.get("count"),int) and isinstance(response.get("items"),list)
assert all(item.get("mode")=="HUMAN" and item.get("status")=="HUMAN_REVIEW" and item.get("handoff_reason") for item in response["items"])
print("PASS | unmanaged unresolved TMS actions are not left under AI control")
print("PASS | automatic handoff cases are paused")
print("PASS | review queue returns valid human cases")
print(f"Human-review count in API: {response['count']}; DB snapshot: {total}")
print("Read-only checks passed. Manually exercise a fresh sandbox conversation for end-to-end behavior.")
