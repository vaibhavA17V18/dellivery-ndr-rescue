#!/usr/bin/env python3
"""Isolated Dellivery integration regression; no live TMS, credentials or volumes."""
import copy, datetime as dt, json, os, pathlib, secrets, subprocess, sys, tempfile, threading, time, urllib.error, urllib.parse, urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from zoneinfo import ZoneInfo

FIXTURES = {
    'ADDRESS': 'ADDRESS_ISSUE', 'LOSTACK': 'ADDRESS_ISSUE',
    'REATTEMPT': 'CUSTOMER_NOT_REACHABLE', 'RTO': 'CUSTOMER_NOT_REACHABLE',
    'PAYMENT': 'CUSTOMER_NOT_REACHABLE', 'STOP': 'CUSTOMER_NOT_REACHABLE',
    'HUMAN': 'CUSTOMER_NOT_REACHABLE',
}

def fixtures():
    out = {}
    for i, (name, reason) in enumerate(FIXTURES.items(), 1):
        awb = 'MOCK-' + name
        out[awb] = dict(awb=awb, ndr_id='NDR-'+name, brand='Synthetic Mock Brand',
            reason_code=reason, attempt_no=2, attempted_at=dt.datetime.now(dt.timezone.utc).isoformat(),
            courier_remark='Synthetic test only', customer={'name':'Synthetic Customer','phone':f'90000000{i:02d}','preferred_language':'en'},
            address={'line1':'Old Test Street','landmark':'Old Test Landmark','city':'Pune','pincode':'411041'},
            payment_mode='COD', cod_amount=400, items=[], status='NDR', opted_out=False, timeline=[])
    return out

class Mock(BaseHTTPRequestHandler):
    rows = fixtures()
    ledger = {}
    counts = {}
    lock = threading.Lock()
    def log_message(self, *args): pass
    def send_json(self, code, body):
        data=json.dumps(body).encode(); self.send_response(code); self.send_header('Content-Type','application/json'); self.send_header('Content-Length',str(len(data))); self.end_headers(); self.wfile.write(data)
    def authorized(self):
        if self.headers.get('Authorization') != 'Bearer '+os.environ.get('MOCK_API_KEY','local-selftest'):
            self.send_json(401, {'error':'unauthorized'}); return False
        return True
    def do_GET(self):
        if not self.authorized(): return
        url=urllib.parse.urlsplit(self.path); path=url.path; q=urllib.parse.parse_qs(url.query)
        with self.lock:
            if path=='/health': return self.send_json(200,{'status':'UP'})
            if path=='/test/counts': return self.send_json(200,self.counts)
            if path=='/v1/ndr':
                rows=[r for r in self.rows.values() if not q.get('awb') or r['awb']==q['awb'][0]]
                if q.get('status',['open'])[0]!='open': rows=[]
                return self.send_json(200,{'data':rows,'next_page':None,'page':1,'total':len(rows)})
            if path.startswith('/v1/pincodes/'):
                valid=path.rsplit('/',1)[-1]=='411041'; return self.send_json(200,{'valid':valid,'serviceable':valid})
            if path.startswith('/v1/shipments/'):
                row=self.rows.get(path.rsplit('/',1)[-1]); return self.send_json(200 if row else 404,row or {'error':'not found'})
            return self.send_json(404,{'error':'not found'})
    def do_POST(self):
        if not self.authorized(): return
        parts=urllib.parse.urlsplit(self.path).path.strip('/').split('/')
        if len(parts)!=4 or parts[:2]!=['v1','shipments']: return self.send_json(404,{'error':'not found'})
        awb, action=parts[2:]; idem=self.headers.get('Idempotency-Key')
        try: payload=json.loads(self.rfile.read(int(self.headers.get('Content-Length','0'))))
        except (ValueError, TypeError): return self.send_json(400,{'error':'invalid JSON'})
        if not idem or not isinstance(payload,dict): return self.send_json(400,{'error':'missing key or payload'})
        with self.lock:
            row=self.rows.get(awb)
            if not row: return self.send_json(404,{'error':'no shipment'})
            saved=self.ledger.get(idem)
            if saved:
                if saved[:3]!=(awb,action,payload): return self.send_json(409,{'error':'idempotency conflict'})
                return self.send_json(200,saved[3])
            if action=='address':
                if set(payload)!={'line1','landmark','city','pincode'} or not all(isinstance(x,str) and x.strip() for x in payload.values()) or payload['pincode']!='411041': return self.send_json(422,{'error':'bad address'})
                row['address']=copy.deepcopy(payload)
            elif action=='reattempt':
                if not payload.get('date') or payload.get('slot') not in ('morning','afternoon','evening'): return self.send_json(422,{'error':'bad slot'})
                try:
                    day=dt.date.fromisoformat(payload['date']); today=dt.datetime.now(ZoneInfo('Asia/Kolkata')).date()
                    if day<today or day>today+dt.timedelta(days=3) or day.weekday()==6: raise ValueError()
                except (ValueError,TypeError): return self.send_json(422,{'error':'bad date'})
                row['next_attempt']={'date':payload['date'],'slot':payload['slot']}; row['status']='REATTEMPT_SCHEDULED'
            elif action=='rto':
                if not payload.get('reason'): return self.send_json(422,{'error':'missing reason'})
                row['status']='RTO_CONFIRMED'
            elif action=='payment-mode':
                if str(payload.get('mode','')).lower()!='prepaid': return self.send_json(422,{'error':'bad mode'})
                row['payment_mode']='PREPAID_PENDING'; row['payment_link']='https://example.invalid/mock-payment-not-payable'
            elif action=='opt-out':
                if payload: return self.send_json(422,{'error':'expected empty body'})
                row['opted_out']=True
            else: return self.send_json(404,{'error':'unknown action'})
            self.counts[awb]=self.counts.get(awb,0)+1
            result=copy.deepcopy(row); self.ledger[idem]=(awb,action,copy.deepcopy(payload),result)
            # Simulate external service applying mutation but returning an error.
            if awb=='MOCK-LOSTACK': return self.send_json(500,{'error':'simulated lost acknowledgement'})
            return self.send_json(200,result)

def request(base,path,payload=None,headers=None):
    r=urllib.request.Request(base+path,data=None if payload is None else json.dumps(payload).encode(),headers={'Content-Type':'application/json',**(headers or {})})
    try:
        with urllib.request.urlopen(r,timeout=130) as response: return json.load(response)
    except urllib.error.HTTPError as e: raise RuntimeError(f'{r.get_method()} {path} HTTP {e.code}') from None

def require(ok,msg):
    if not ok: raise AssertionError(msg)

def exercise():
    base='http://ndr-operations:8080'; mock='http://mock-tms:8090'; key=os.environ['MOCK_API_KEY']; auth={'Authorization':'Bearer '+key}; ops={'X-Ops-Token':os.environ['OPS_TOKEN']}
    def shipment(awb): return request(mock,'/v1/shipments/'+awb,headers=auth)
    def send(cid,msg): return request(base,f'/api/eval/conversations/{cid}/messages',{'text':msg})
    def status(cid): return request(base,f'/api/ops/evaluation/{cid}',headers=ops)
    def start(awb): return request(base,'/api/eval/conversations',{'awb':awb,'tms_api_key':key})['conversation_id']
    for host,path,headers in [(mock,'/health',auth),('http://tms-integration:8080','/actuator/health',{}),(base,'/actuator/health',{}),('http://ai-intelligence:8000','/health',{})]:
        deadline=time.monotonic()+180
        while True:
            try:
                require(request(host,path,headers=headers).get('status')=='UP','not UP'); break
            except Exception:
                if time.monotonic()>deadline: raise RuntimeError('Service health timeout: '+host)
                time.sleep(3)
        print('PASS | Health '+host,flush=True)
    day=dt.datetime.now(ZoneInfo('Asia/Kolkata')).date()+dt.timedelta(days=1)
    if day.weekday()==6: day+=dt.timedelta(days=1)
    expected_address={'line1':'Flat 4 Regression Test Road','landmark':'Test Library','city':'Pune','pincode':'411041'}
    def check(name,action,outcome,turns,verify):
        awb='MOCK-'+name; cid=start(awb)
        if name=='REATTEMPT':
            today=dt.datetime.now(ZoneInfo('Asia/Kolkata')).date(); sunday=today+dt.timedelta(days=(6-today.weekday())%7)
            send(cid,'haan');send(cid,'reschedule '+sunday.isoformat())
            chat=request(base,f'/api/chat/{cid}');require(not status(cid)['actions'] and sunday.isoformat() in chat['messages'][-1]['text'],'Sunday should explain rejected date without writing')
            send(cid,'Please reschedule for '+day.isoformat())
            require(not status(cid)['actions'],'Incomplete schedule must not write')
            send(cid,'afternoon')
            require(request(base,f'/api/chat/{cid}').get('confirmation')=='schedule' and not status(cid)['actions'],'Schedule requires confirmation')
            send(cid,'no');require(not status(cid)['actions'],'Declining must not write')
            send(cid,'evening')
            require(request(base,f'/api/chat/{cid}').get('confirmation')=='schedule' and not status(cid)['actions'],'Edited schedule requires fresh confirmation')
        else:
            for turn in turns: send(cid,turn)
        if name in ('ADDRESS','LOSTACK'):
            require(status(cid)['mode']=='AI' and not status(cid)['actions'], 'Action executed or AI lost before confirmation')
            require(request(base,f'/api/chat/{cid}').get('confirmation')=='address','Address must offer confirmation')
            if name=='ADDRESS':
                send(cid,'no');require(not status(cid)['actions'],'Declining address must not write')
                send(cid,'address: Flat 7 Regression Test Road')
                require(request(base,f'/api/chat/{cid}').get('confirmation')=='address' and not status(cid)['actions'],'Edited address must be confirmed again')
            send(cid,'yes that is correct')
        elif name!='STOP'  and status(cid)['mode']=='AI' and not status(cid)['actions']:
            send(cid,'yes that is correct')
        until=time.monotonic()+180
        while True:
            state=status(cid)
            if state['mode']=='HUMAN': raise AssertionError('Unexpected handoff: '+str([(x['kind'],x['detail']) for x in state['events'] if x['kind']=='HUMAN_HANDOFF']))
            if state['mode']=='CLOSED' and any(a['status']=='SUCCEEDED' for a in state['actions']): break
            if time.monotonic()>until: raise AssertionError('No confirmed action: '+str([(a['action_type'],a['status']) for a in state['actions']]))
            time.sleep(3)
        require(state['outcome']==outcome,'Unexpected outcome: '+state['outcome'])
        require(len(state['actions'])==1 and state['actions'][0]['action_type']==action and state['actions'][0]['status']=='SUCCEEDED','Action audit mismatch')
        require(verify(shipment(awb)),'Independent mock read-back differs')
        require(request(mock,'/test/counts',headers=auth).get(awb)==1,'Mutation count not exactly one')
        # Re-send confirmation after closure: no new external mutation permitted.
        send(cid,'yes that is correct')
        require(request(mock,'/test/counts',headers=auth).get(awb)==1,'Closed conversation duplicated write')
    errors=[]
    addr_turns=['address: '+expected_address['line1'],'landmark: '+expected_address['landmark'],'city: Pune','411041','what now']
    scenarios=[
        ('ADDRESS','address','address_update',addr_turns,lambda s:s['address']=={**expected_address,'line1':'Flat 7 Regression Test Road'}),
        ('LOSTACK','address','address_update',addr_turns,lambda s:s['address']==expected_address),
        ('REATTEMPT','reattempt','reattempt',[f'Please reschedule delivery for {day.isoformat()} afternoon'],lambda s:s.get('next_attempt')=={'date':day.isoformat(),'slot':'evening'}),
        ('RTO','rto','rto',['I did not order this. Please cancel the delivery.'],lambda s:s['status']=='RTO_CONFIRMED'),
        ('PAYMENT','payment-mode','prepaid',['I want to pay online. Please switch to prepaid.'],lambda s:s['payment_mode']=='PREPAID_PENDING'),
        ('STOP','opt-out','opt_out',['STOP'],lambda s:s['opted_out'] is True),
    ]
    for item in scenarios:
        try: check(*item); print('PASS | '+item[0]+' — conversation, action, independent GET, one mutation',flush=True)
        except Exception as e: errors.append(item[0]); print('FAIL | '+item[0]+' | '+str(e),flush=True)
    try:
        cid=start('MOCK-HUMAN');send(cid,'I want to talk to a human about delivery')
        require(status(cid)['mode']=='HUMAN','No human handoff'); require(not status(cid)['actions'],'Unexpected mutation')
        require(any(str(x['conversation_id'])==cid for x in request(base,'/api/ops/handoffs',headers=ops)['items']),'Not in handoff queue')
        print('PASS | HUMAN — handoff visible, no mutation',flush=True)
    except Exception as e: errors.append('HUMAN');print('FAIL | HUMAN | '+str(e),flush=True)
    print(f'LOCAL MOCK RESULT: {7-len(errors)}/7 scenarios passed',flush=True)
    if errors: raise SystemExit(1)

def run():
    root=pathlib.Path.cwd(); require((root/'compose.yaml').is_file(),'Run from the existing project root')
    names=['postgres','redis','tms-integration','ndr-operations','ai-intelligence']; images={}
    for name in names:
        cid=subprocess.check_output(['docker','compose','ps','-q',name],text=True).strip()
        if not cid: raise RuntimeError('Start original container first: '+name)
        images[name]=subprocess.check_output(['docker','inspect','--format','{{.Image}}',cid],text=True).strip()
        # Explicit local image tag, uniquely associated with the exact running image.
    project='dellivery-mock-'+secrets.token_hex(4); tags={}; started=False
    dbpass=secrets.token_hex(32); token=secrets.token_hex(32); op=secrets.token_hex(32); api='mock-'+secrets.token_hex(24)
    with tempfile.TemporaryDirectory(prefix=project+'-') as temp:
        temp=pathlib.Path(temp); runner=temp/'runner.py'; runner.write_bytes(pathlib.Path(__file__).read_bytes()); runner.chmod(0o644)
        init=temp/'init.sql'; init.write_text('\n'.join(f"CREATE ROLE {s}_user LOGIN PASSWORD '{dbpass}'; CREATE SCHEMA {s} AUTHORIZATION {s}_user; GRANT CONNECT ON DATABASE dellivery TO {s}_user; ALTER ROLE {s}_user IN DATABASE dellivery SET search_path TO {s};" for s in ('tms','ndr','ai'))); init.chmod(0o644)
        compose=temp/'compose.json'; cmd=['docker','compose','-p',project,'-f',str(compose)]
        try:
            for name,img in images.items():
                tag=f'{project}-{name}:local'; subprocess.run(['docker','image','tag',img,tag],check=True); tags[name]=tag
            common={'INTERNAL_SERVICE_TOKEN':token}
            spec={'services':{
                'postgres':{'image':tags['postgres'],'environment':{'POSTGRES_DB':'dellivery','POSTGRES_USER':'postgres','POSTGRES_PASSWORD':dbpass},'volumes':['db:/var/lib/postgresql/data',str(init)+':/docker-entrypoint-initdb.d/01-test.sql:ro'],'healthcheck':{'test':['CMD-SHELL','pg_isready -U postgres -d dellivery -h 127.0.0.1'],'interval':'3s','timeout':'3s','retries':30}},
                'redis':{'image':tags['redis'],'healthcheck':{'test':['CMD','redis-cli','ping'],'interval':'3s','timeout':'3s','retries':30}},
                'mock-tms':{'image':tags['ai-intelligence'],'entrypoint':['python','/test/runner.py','--serve'],'command':[],'environment':{'MOCK_API_KEY':api,'OPS_TOKEN':op},'volumes':[str(runner)+':/test/runner.py:ro']},
                'tms-integration':{'image':tags['tms-integration'],'environment':{**common,'TMS_DB_PASSWORD':dbpass,'TMS_API_KEY':api,'TMS_API_BASE_URL':'http://mock-tms:8090','TMS_POLLING_ENABLED':'false','TMS_OUTBOX_ENABLED':'false','NDR_OPERATIONS_URL':'http://ndr-operations:8080'},'depends_on':{'postgres':{'condition':'service_healthy'},'redis':{'condition':'service_healthy'}}},
                'ndr-operations':{'image':tags['ndr-operations'],'environment':{**common,'NDR_DB_PASSWORD':dbpass,'OPS_TOKEN':op,'EVAL_ENABLED':'true','NDR_PROCESSING_ENABLED':'true','REMINDER_MINUTES':'10000','VOICE_MINUTES':'10000','TMS_INTERNAL_URL':'http://tms-integration:8080','AI_INTERNAL_URL':'http://ai-intelligence:8000'},'depends_on':{'postgres':{'condition':'service_healthy'}}},
                'ai-intelligence':{'image':tags['ai-intelligence'],'environment':{**common,'AI_DB_PASSWORD':dbpass,'GEMINI_API_KEY':'','CHROMA_PATH':'/chroma'},'volumes':['chroma:/chroma'],'depends_on':{'postgres':{'condition':'service_healthy'}}},
            },'networks':{'default':{'internal':True}},'volumes':{'db':{},'chroma':{}}}
            compose.write_text(json.dumps(spec)); compose.chmod(0o600)
            print('Starting isolated test project: '+project+' (original containers untouched)',flush=True); started=True
            subprocess.run(cmd+['up','-d','--pull','never','--no-build'],check=True)
            result=subprocess.run(cmd+['exec','-T','mock-tms','python','/test/runner.py','--exercise'])
            # Audit the durable TMS records separately from the conversation API.
            audit = subprocess.check_output(cmd+['exec','-T','postgres','psql','-U','postgres','-d','dellivery','-At','-v','ON_ERROR_STOP=1','-c',"SELECT count(*) FROM tms.writes WHERE status='SUCCEEDED' AND awb LIKE 'MOCK-%'"],text=True).strip()
            print('Verified durable TMS write rows: '+audit+' (expected 6)',flush=True)
            if result.returncode==0 and audit!='6':
                print('FAIL | Unexpected number of successful TMS writes',flush=True)
                return 1
            if result.returncode:
                print('Mock test failed. Isolated service logs:',flush=True)
                subprocess.run(cmd+['logs','--tail=30','tms-integration','ndr-operations','ai-intelligence'])
            return result.returncode
        finally:
            if started:
                print('Removing only the isolated test containers and volumes: '+project,flush=True)
                subprocess.run(cmd+['down','-v','--remove-orphans'])
            for tag in tags.values(): subprocess.run(['docker','image','rm',tag],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)

if __name__=='__main__':
    if '--serve' in sys.argv: ThreadingHTTPServer(('0.0.0.0',8090),Mock).serve_forever()
    elif '--exercise' in sys.argv: exercise()
    else: sys.exit(run())
