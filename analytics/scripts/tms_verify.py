import os, json, time, uuid, urllib.request, urllib.error, collections, random, argparse
from datetime import datetime, timedelta
from zoneinfo import ZoneInfo
from pathlib import Path

BASE='https://d2fx6o52qv8n2b.cloudfront.net'
KEY=os.environ.get('TMS_API_KEY')
if not KEY: raise SystemExit('Set TMS_API_KEY in your terminal first.')
parser=argparse.ArgumentParser()
parser.add_argument('--payment-only', action='store_true')
args=parser.parse_args()
OUT=Path('data/raw/tms_verification'); OUT.mkdir(parents=True,exist_ok=True)
report=[]; calls=collections.deque(); stats=collections.Counter()
def schema(x):
    if isinstance(x,dict): return {k:schema(v) for k,v in x.items()}
    if isinstance(x,list): return [schema(x[0])] if x else []
    return type(x).__name__
def record(name,ok,detail=None):
    row={'test':name,'result':ok,'detail':detail}; report.append(row); print(json.dumps(row),flush=True)
    (OUT/('payment_retest.json' if args.payment_only else 'report.json')).write_text(json.dumps(report,indent=2))
def req(path,body=None,key=None):
    headers={'Authorization':'Bearer '+KEY,'Content-Type':'application/json'}
    if key: headers['Idempotency-Key']=key
    # Do not retry creation requests: a failed response may hide a successful creation.
    attempts=4 if body is None or key else 1
    for i in range(attempts):
        while calls and time.monotonic()-calls[0]>=60: calls.popleft()
        if len(calls)>=20: time.sleep(max(0,60-(time.monotonic()-calls[0]))+.1); continue_wait=True
        else: continue_wait=False
        if continue_wait:
            while calls and time.monotonic()-calls[0]>=60: calls.popleft()
        calls.append(time.monotonic()); stats['requests']+=1
        r=urllib.request.Request(BASE+path,data=None if body is None else json.dumps(body).encode(),headers=headers)
        try:
            with urllib.request.urlopen(r,timeout=20) as res: return res.status,json.load(res)
        except urllib.error.HTTPError as e:
            status=e.code; stats[str(status)]+=1
            if (status==429 or status>=500) and i+1<attempts:
                try: delay=float(e.headers.get('Retry-After','0'))
                except ValueError: delay=0
                time.sleep(max(delay,2**i)+random.random()); continue
            return status,{}
        except (OSError,ValueError):
            stats['transport_or_parse_error']+=1
            if i+1<attempts: time.sleep(2**i+random.random()); continue
            return 0,{}
def get(path):
    s,d=req(path)
    if s!=200: raise RuntimeError('GET status '+str(s))
    return d
def run(name,fn):
    try:
        ok,detail=fn(); record(name,'PASS' if ok else 'FAIL',detail)
    except Exception as e: record(name,'UNVERIFIED',type(e).__name__ if not isinstance(e,RuntimeError) else str(e))
def pages():
    a=get('/v1/ndr?status=open&page=1&per_page=50'); b=get('/v1/ndr?status=open&page=2&per_page=50'); x={r['ndr_id'] for r in a['data']}; y={r['ndr_id'] for r in b['data']}
    return a['next_page']==2 and not x&y and len(x)==len(a['data']) and len(y)==len(b['data']),{'counts':[len(x),len(y)],'total':a['total'],'next_pages':[a['next_page'],b['next_page']],'overlap':len(x&y),'schema':schema(a)}
def fresh():
    s,d=req('/v1/sandbox/ndr',{'reason_code':'CUSTOMER_NOT_REACHABLE','language':'en','customer_name':'Test Customer'})
    if s not in (200,201) or not d.get('awb'): raise RuntimeError('Synthetic creation status '+str(s))
    return d['awb']
def shipment(a): return get('/v1/shipments/'+a)
def write(a,action,body,key): return req('/v1/shipments/'+a+'/'+action,body,key)
def date():
    d=datetime.now(ZoneInfo('Asia/Kolkata')).date()+timedelta(days=1)
    if d.weekday()==6: d+=timedelta(days=1)
    return d.isoformat()
def reattempt():
    a=fresh(); before=shipment(a); k=str(uuid.uuid4()); body={'date':date(),'slot':'morning','note':'Sandbox verification'}
    s,r=write(a,'reattempt',body,k); mid=shipment(a)
    s2,r2=write(a,'reattempt',body,k); after=shipment(a)
    expected={'date':body['date'],'slot':body['slot']}
    ok=s in (200,201) and s2 in (200,201) and mid.get('next_attempt')==expected and after.get('next_attempt')==expected and len(mid['timeline'])>len(before['timeline']) and mid['timeline']==after['timeline']
    return ok,{'http':[s,s2],'before_status':before['status'],'after_status':after['status'],'timeline_counts':[len(z['timeline']) for z in (before,mid,after)],'event_types':[e['event'] for e in after['timeline']],'shipment_schema':schema(after),'write_schema':schema(r)}
def pincode():
    a=get('/v1/ndr?status=open&page=1&per_page=50')['data'][0]; d=get('/v1/pincodes/'+a['address']['pincode']); s,b=req('/v1/pincodes/000000'); return d.get('valid') is True and d.get('serviceable') is True,{'existing':{k:d.get(k) for k in ('valid','serviceable')},'negative_http':s,'negative_flags':{k:b.get(k) for k in ('valid','serviceable')},'valid_but_unserviceable':'VERIFIED' if s==200 and b.get('valid') is True and b.get('serviceable') is False else 'UNVERIFIED'}
def action_test(action):
    a=fresh(); before=shipment(a); body={}
    if action=='address':
        p=before['address']['pincode']; check=get('/v1/pincodes/'+p)
        if not(check.get('valid') and check.get('serviceable')): raise RuntimeError('Test address not serviceable')
        body={'line1':'42 Sandbox Test Street','landmark':'Test landmark','city':before['address']['city'],'pincode':p}
    elif action=='payment-mode': body={'mode':'prepaid'}
    elif action=='rto': body={'reason':'Customer refused'}
    s,r=write(a,action,body,str(uuid.uuid4())); after=shipment(a)
    if action=='address': ok=after['address'].get('line1')==body['line1'] and after['address'].get('pincode')==body['pincode']
    elif action=='payment-mode':
        link=r.get('payment_link')
        link_present=isinstance(link,str) and bool(link.strip())
        old_count=sum(e.get('event')=='PAYMENT_LINK_SENT' for e in before['timeline'])
        new_count=sum(e.get('event')=='PAYMENT_LINK_SENT' for e in after['timeline'])
        ok=link_present and new_count==old_count+1 and str(before.get('payment_mode','')).upper()=='COD'
        return s in (200,201) and ok,{'http':s,'before_payment_mode':before.get('payment_mode'),'response_payment_mode':r.get('payment_mode'),'after_payment_mode':after.get('payment_mode'),'payment_link_present':link_present,'new_payment_link_events':new_count-old_count,'event_types':[e['event'] for e in after['timeline']],'payment_completion':'UNVERIFIED','response_schema':schema(r)}
    elif action=='opt-out': ok=after.get('opted_out') is True
    else: ok='RTO' in str(after.get('status','')).upper()
    return s in (200,201) and ok,{'http':s,'before_status':before['status'],'after_status':after['status'],'timeline_counts':[len(before['timeline']),len(after['timeline'])],'event_types':[e['event'] for e in after['timeline']],'response_schema':schema(r),'payment_link_present':bool(r.get('payment_link')) if action=='payment-mode' else None}
if args.payment_only:
    run('payment-mode initiation',lambda:action_test('payment-mode'))
else:
    run('Authentication and two-page pagination',pages)
    run('Pincode checks',pincode)
    run('Reattempt persistence and idempotency',reattempt)
    for action in ('address','payment-mode','rto','opt-out'): run(action,lambda a=action:action_test(a))
record('Observed transport behavior','INFO',dict(stats))
record('Production retry and rate limiter','UNVERIFIED','Harness uses bounded retries and local 20/min pacing; shared production limiter, injected failures and full pagination scan require separate tests.')
print('Report:',OUT/('payment_retest.json' if args.payment_only else 'report.json'))
