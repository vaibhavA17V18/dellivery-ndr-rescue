"""Explicit, opt-in test against a separate sandbox tenant. No secret values printed."""
import json,os,time,urllib.request,urllib.error
from datetime import datetime,timedelta
from zoneinfo import ZoneInfo
from pathlib import Path
TMS="https://d2fx6o52qv8n2b.cloudfront.net"
APP=os.getenv("EVAL_BASE","http://127.0.0.1:8088")
def request(base,path,payload=None,key=None,method=None):
    headers={"Content-Type":"application/json"}
    if key:headers["Authorization"]="Bearer "+key
    req=urllib.request.Request(base+path,data=json.dumps(payload).encode() if payload is not None else None,headers=headers,method=method)
    for i in range(4 if payload is None else 1):
        try:
            with urllib.request.urlopen(req,timeout=90) as r:return json.load(r)
        except urllib.error.HTTPError as e:
            if payload is not None or e.code not in (429,500,502,503,504) or i==3:raise
            time.sleep(2**i)
def main():
    key=os.environ["EVAL_TMS_API_KEY"]
    if not key:raise ValueError("Separate sandbox key required")
    today=datetime.now(ZoneInfo("Asia/Kolkata")).date()
    delivery=next(today+timedelta(days=d) for d in (1,2,3) if (today+timedelta(days=d)).weekday()!=6)
    event=request(TMS,"/v1/sandbox/ndr",{"reason_code":"CUSTOMER_NOT_REACHABLE","language":"en","customer_name":"Integration Test"},key)
    awb=event["awb"]
    result=request(APP,"/api/eval/conversations",{"awb":awb,"tms_api_key":key})
    cid=result["conversation_id"];assert result["messages"]
    request(APP,f"/api/eval/conversations/{cid}/messages",{"text":f"Please deliver on {delivery} morning"})
    for attempt in range(25):
        shipment=request(TMS,"/v1/shipments/"+awb,key=key)
        slot=shipment.get("next_attempt") or {}
        if slot.get("date")==str(delivery) and slot.get("slot")=="morning":break
        time.sleep(5)
    assert slot.get("date")==str(delivery) and slot.get("slot")=="morning","Actual TMS slot does not match"
    print("PASS | Customer request produced correct external TMS reattempt")
if __name__=="__main__":main()
