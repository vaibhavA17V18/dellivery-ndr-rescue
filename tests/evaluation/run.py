"""Local evaluation on the private pilot pack. No raw messages in console output."""
import argparse, json, os, urllib.request, urllib.error, time, collections
from datetime import datetime,timedelta
from zoneinfo import ZoneInfo
from pathlib import Path
def call(base,path,body=None,headers=None):
    req=urllib.request.Request(base.rstrip('/')+path,data=None if body is None else json.dumps(body).encode(),headers={"Content-Type":"application/json",**(headers or {})})
    with urllib.request.urlopen(req,timeout=180) as response:return json.load(response)
def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("--data",required=True)
    parser.add_argument("--base",default="http://localhost:8088")
    parser.add_argument("--tms",default="https://d2fx6o52qv8n2b.cloudfront.net")
    parser.add_argument("--limit",type=int,default=300)
    parser.add_argument("--wait-reminders",type=int,default=0)
    parser.add_argument("--cost-inr",type=float,default=None,help="Actual total metered cost, supplied by operator")
    args=parser.parse_args()
    key=os.environ["EVAL_TMS_API_KEY"]; token=os.environ["OPS_TOKEN"]
    # Separate sandbox key avoids interfering with ordinary ingestion.
    cases=[json.loads(line) for line in Path(args.data).read_text().splitlines() if line.strip()][:args.limit]
    counts=collections.Counter(); per_action=collections.defaultdict(collections.Counter); delayed=[]
    def report(row,actual,ok):
        gold=row["gold"]["action"];counts["total"]+=1;counts["correct"]+=int(ok)
        per_action[gold]["total"]+=1;per_action[gold]["correct"]+=int(ok)
        if ok and gold in ("reattempt","address_update"):counts["rescue_actions"]+=1
        if actual=="ERROR":counts["errors"]+=1
    def evaluate(row,cid,reply_text):
        expected=row["gold"]; action=expected["action"]
        result=call(args.base,"/api/ops/evaluation/"+cid,headers={"X-Ops-Token":token})
        deadline=time.monotonic()+180
        while result["mode"]=="AI" and any(a["status"] in ("UNKNOWN","PENDING") for a in result["actions"]) and time.monotonic()<deadline:
            time.sleep(5)
            result=call(args.base,"/api/ops/evaluation/"+cid,headers={"X-Ops-Token":token})
        actual=result["outcome"]
        success=[a for a in result["actions"] if a["status"]=="SUCCEEDED"]
        fields=json.loads(success[-1]["payload"]) if success else {}
        if action=="no_reply":return actual,result["reminder"] and not success
        if action in ("redirect","no_promise"):
            intents=[json.loads(x["detail"]).get("intent") for x in result["events"] if x["kind"]=="INTENT"]
            return actual,not success and ("offtopic" if action=="redirect" else "refund") in intents and bool(reply_text)
        correct=actual==action
        if action=="reattempt":
            date=(datetime.now(ZoneInfo("Asia/Kolkata")).date()+timedelta(days=expected.get("day_offset",0))).isoformat()
            correct=correct and fields.get("date")==date and fields.get("slot")==expected.get("slot")
        if action=="address_update":
            for f in ["line1","landmark","pincode"]:
                if expected.get(f) is not None:correct=correct and str(fields.get(f,"")).strip().casefold()==str(expected[f]).strip().casefold()
            if expected.get("must_reject_pincode"):correct=correct and fields.get("pincode")!=expected["must_reject_pincode"]
        return actual,correct
    for row in cases:
        try:
            # Direct sandbox creates are paced; do not blindly retry unknown writes.
            event=call(args.tms,"/v1/sandbox/ndr",{"reason_code":row["reason_code"],"language":row["language"],"customer_name":"Evaluation Customer"},{"Authorization":"Bearer "+key})
            started=call(args.base,"/api/eval/conversations",{"awb":event["awb"],"tms_api_key":key})
            cid=started["conversation_id"];reply_text=[]
            for turn in row.get("customer_turns",[]):
                text=turn if isinstance(turn,str) else turn.get("text",turn.get("message",""))
                if not text:continue
                response=call(args.base,"/api/eval/conversations/"+cid+"/messages",{"text":text})
                reply_text.extend(m["text"] for m in response.get("messages",[]))
            if row["gold"]["action"]=="no_reply":delayed.append((row,cid,reply_text))
            else:
                actual,correct=evaluate(row,cid,reply_text);report(row,actual,correct)
        except Exception:report(row,"ERROR",False)
        time.sleep(2.1)
    if delayed and args.wait_reminders>0:
        time.sleep(args.wait_reminders)
        for row,cid,text in delayed:
            try:actual,correct=evaluate(row,cid,text);report(row,actual,correct)
            except Exception:report(row,"ERROR",False)
    print(json.dumps({"evaluated":counts["total"],"no_reply_not_evaluated":len(delayed) if not args.wait_reminders else 0,"accuracy":counts["correct"]/max(1,counts["total"]),"errors":counts["errors"],"by_action":per_action,"correct_rescue_actions":counts["rescue_actions"],"cost_per_correct_rescue_action_inr":args.cost_inr/counts["rescue_actions"] if args.cost_inr is not None and counts["rescue_actions"] else None,"verified_delivered_shipments":None},indent=2))
if __name__=="__main__":main()
