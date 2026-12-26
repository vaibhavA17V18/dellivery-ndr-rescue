"""Opt-in, live sandbox regression. Creates fresh synthetic shipments in a mock TMS tenant.
The seeded mode intentionally uses selected, untouched MOCK shipments; never run against real data."""
import argparse, json, os, time, urllib.request, urllib.error, uuid
from pathlib import Path
TMS="https://d2fx6o52qv8n2b.cloudfront.net"
def request(base,path,payload=None,headers=None):
    req=urllib.request.Request(base+path,data=None if payload is None else json.dumps(payload).encode(),
        headers={"Content-Type":"application/json",**(headers or {})})
    for i in range(5 if payload is None else 1):
        try:
            with urllib.request.urlopen(req,timeout=150) as response:return json.load(response)
        except urllib.error.HTTPError as e:
            if payload is not None or e.code not in (429,500,502,503,504) or i==4:
                raise RuntimeError(f"{'GET' if payload is None else 'POST'} {path} failed with HTTP {e.code}; request_id={e.headers.get('x-amz-cf-id', 'unavailable')}") from None
            time.sleep(max(2**i, int(e.headers.get("Retry-After","0")) if e.headers.get("Retry-After","0").isdigit() else 0))
def require(condition,message):
    if not condition:raise AssertionError(message)
def main():
    parser=argparse.ArgumentParser()
    mode=parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--create-sandbox",action="store_true")
    mode.add_argument("--use-existing-sandbox",action="store_true")
    mode.add_argument("--use-seeded-cases",action="store_true")
    parser.add_argument("--wait-seconds",type=int,default=1080)
    args=parser.parse_args()
    env={}
    for line in Path(".env").read_text().splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            k,v=line.split("=",1);env[k.strip()]=v.strip().strip('"').strip("'")
    token=env["OPS_TOKEN"]
    app=f"http://127.0.0.1:{int(env.get('PUBLIC_PORT','8088'))}"
    if args.use_seeded_cases:
        key=env.get("TMS_API_KEY")
        if not key or key=="replace_me":raise RuntimeError("No primary mock sandbox API key configured")
    elif args.use_existing_sandbox:
        key=os.environ.get("EVAL_TMS_API_KEY") or env.get("TMS_API_KEY")
        if not key or key=="replace_me":raise RuntimeError("No sandbox API key configured")
        print("Using existing mock sandbox; creating fresh test shipments only",flush=True)
    else:
        key=request(TMS,"/v1/sandbox/tenants",{"name":"recovery-smoke-"+uuid.uuid4().hex[:10]})["api_key"]
    auth={"Authorization":"Bearer "+key}
    def get_tms(path):return request(TMS,path,headers=auth)
    seeded={}
    if args.use_seeded_cases:
        import hashlib, subprocess
        from urllib.parse import quote
        fingerprint=hashlib.sha256(key.encode()).hexdigest()
        sql=f"""
        SELECT c.reason_code,s.awb,c.ndr_id
        FROM ndr.cases c
        JOIN ndr.shipments s ON s.id=c.shipment_id
        JOIN ndr.customers u ON u.id=s.customer_id
        JOIN tms.connections k ON k.id=c.connection_id
        LEFT JOIN ndr.brand_config b ON b.brand_id=s.brand_id
        WHERE k.key_fingerprint='{fingerprint}' AND c.status='OPEN'
          AND NOT u.opted_out
          AND NOT EXISTS (SELECT 1 FROM ndr.cases x JOIN ndr.conversations v ON v.case_id=x.id WHERE x.shipment_id=s.id)
          AND (b.brand_id IS NULL OR (jsonb_exists(b.languages,'en') AND jsonb_exists(b.languages,'hinglish') AND jsonb_exists(b.allowed_actions,'address')))
        ORDER BY c.priority_score DESC,c.attempted_at DESC LIMIT 2000
        """
        cmd=['docker','compose','exec','-T','postgres','sh','-c',
             'PGPASSWORD="$POSTGRES_PASSWORD" psql -X -w -U "$POSTGRES_USER" -d "$POSTGRES_DB" -At -v ON_ERROR_STOP=1 -c "$1"','sh',sql]
        candidates=[line.split('|') for line in subprocess.check_output(cmd,text=True).splitlines() if line]
        for label in ('ADDRESS_ISSUE','CUSTOMER_NOT_REACHABLE'):
            for reason,awb,ndr_id in candidates:
                if (reason=='ADDRESS_ISSUE')!=(label=='ADDRESS_ISSUE'):continue
                print('Checking existing mock case:',awb,flush=True)
                data=get_tms('/v1/ndr?status=open&awb='+quote(awb,safe='')+'&page=1&per_page=50').get('data',[])
                if not data or max(data,key=lambda x:x.get('attempted_at','')).get('ndr_id')!=ndr_id:continue
                shipment=get_tms('/v1/shipments/'+quote(awb,safe=''))
                if shipment.get('opted_out'):continue
                if label=='ADDRESS_ISSUE':
                    pin=str(shipment.get('address',{}).get('pincode',''))
                    if not pin.isdigit() or len(pin)!=6:continue
                    check=get_tms('/v1/pincodes/'+pin)
                    if not (check.get('valid') and check.get('serviceable')):continue
                seeded[label]=awb
                break
            require(label in seeded,'No eligible untouched mock case for '+label)
        print('PASS | Existing mock cases verified against external TMS',flush=True)
    def start(reason):
        if args.use_seeded_cases:
            awb=seeded[reason]
            result=request(app,"/api/eval/conversations",{"awb":awb,"tms_api_key":key})
            return awb,result["conversation_id"]
        print(f"Creating synthetic shipment: {reason}",flush=True)
        e=request(TMS,"/v1/sandbox/ndr",{"reason_code":reason,"language":"ta","customer_name":"Regression Test"},auth)
        awb=e["awb"]
        result=request(app,"/api/eval/conversations",{"awb":awb,"tms_api_key":key})
        return awb,result["conversation_id"]
    def send(cid,text):
        return request(app,f"/api/eval/conversations/{cid}/messages",{"text":text})
    def status(cid):return request(app,f"/api/chat/{cid}")
    def eval_state(cid):return request(app,f"/api/ops/evaluation/{cid}",headers={"X-Ops-Token":token})
    awb,cid=start("ADDRESS_ISSUE")
    shipment=get_tms("/v1/shipments/"+awb)
    addr=shipment["address"]
    pin=str(addr["pincode"])
    check=get_tms("/v1/pincodes/"+pin)
    require(check.get("valid") and check.get("serviceable"),"New sandbox case has an unserviceable original pin; run on another fresh case.")
    send(cid,"hinglish me baat karo")
    require(status(cid).get("language")=="hinglish","Hinglish did not become the conversation language")
    require(status(cid).get("mode")=="AI","Language choice incorrectly escalated")
    send(cid,"Talk in English")
    require(status(cid).get("language")=="en","English did not override Hinglish")
    print("PASS | Explicit language switches retain AI ownership",flush=True)
    payload={"line1":"Flat 4 Regression Test Road","landmark":"Test Library","city":addr["city"],"pincode":pin}
    send(cid,f"address: {payload['line1']}")
    send(cid,f"landmark: {payload['landmark']}")
    send(cid,f"city: {payload['city']}")
    send(cid,pin)
    send(cid,"what now")
    require(status(cid).get("mode")=="AI","Valid partial address or follow-up escalated")
    require(not eval_state(cid)["actions"],"External mutation occurred before address confirmation")
    print("PASS | Partial address retained and follow-up did not hand off",flush=True)
    send(cid,"yes that is correct")
    def diagnostics(e):
        print("Recovery status:",e.get("mode"),"Outcome:",e.get("outcome"),flush=True)
        for a in e.get("actions",[]):print("Action:",a.get("action_type"),a.get("status"),flush=True)
        for event in e.get("events",[]):
            if event.get("kind") in {"HUMAN_HANDOFF","TMS_WRITE_UNCONFIRMED","TMS_WRITE_CONFIRMED","TMS_RETRY_SCHEDULED"}:
                detail=event.get("detail",{})
                if isinstance(detail,str):detail=json.loads(detail)
                print(event["kind"],{k:detail.get(k) for k in ("reason","http_status","provider_status","attempt_count","round","wait_seconds") if k in detail},flush=True)
    deadline=time.monotonic()+args.wait_seconds
    while True:
        e=eval_state(cid)
        if e["mode"]=="HUMAN":
            diagnostics(e);raise AssertionError("Address recovery reached human review; reason printed above.")
        if e["mode"]=="CLOSED":break
        if time.monotonic()>deadline:
            diagnostics(e);raise AssertionError("Write not yet verified; pending action retained for reconciliation.")
        time.sleep(5)
    require(e["outcome"]=="address_update","Incorrect NDR outcome")
    actions=[a for a in e["actions"] if a["action_type"]=="address"]
    require(len(actions)==1 and actions[0]["status"]=="SUCCEEDED","NDR action missing, duplicated or not successful")
    actual=get_tms("/v1/shipments/"+awb)["address"]
    require(all(str(actual.get(f,"")).strip().casefold()==str(v).strip().casefold() for f,v in payload.items()),"External TMS address differs")
    print("PASS | Actual original TMS address verified, one successful NDR action",flush=True)
    _,other=start("CUSTOMER_NOT_REACHABLE")
    send(other,"I want to talk to a human about delivery")
    require(status(other)["mode"]=="HUMAN","Explicit human request did not hand off")
    queue=request(app,"/api/ops/handoffs",headers={"X-Ops-Token":token})
    require(any(row["conversation_id"]==other for row in queue["items"]),"Human handoff not visible in review queue")
    print("PASS | Explicit human handoff appears in the operations queue",flush=True)
if __name__=="__main__":main()
