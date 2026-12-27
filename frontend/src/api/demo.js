// Browser-only demonstration data. Never use this adapter for actual TMS or provider requests.
export const demoId=()=>new URLSearchParams(window.location.search).get('demo');
const prefix='dellivery-public-demo-v1:';
const idOk=/^[a-f0-9-]{36}$/i;
const now=()=>new Date().toISOString();
const add=(c,kind)=>c.timeline.unshift({kind,created_at:now(),detail:'{}'});
const say=(c,actor,text)=>c.chat.messages.push({actor,text});
function seed(){
 const cases=[
  {id:'demo-1',awb:'DEMO-1001',brand:'Sample Beauty',reason_code:'ADDRESS_ISSUE',attempt_no:2},
  {id:'demo-2',awb:'DEMO-1002',brand:'Sample Home',reason_code:'CUSTOMER_NOT_REACHABLE',attempt_no:3},
  {id:'demo-3',awb:'DEMO-1003',brand:'Sample Beauty',reason_code:'COD_NOT_READY',attempt_no:1}
 ].map(c=>({...c,status:'OPEN',conversation_id:null,timeline:[],chat:{messages:[],mode:'AI',language:'en',confirmation:null}}));
 const brands=['Sample Beauty','Sample Home'].map((name,i)=>({id:'brand-'+i,name,tone:'friendly',allowed_actions:JSON.stringify(['address','reattempt','payment-mode','rto','opt-out']),languages:JSON.stringify(['en','hi','hinglish','ta']),policy_status:'NONE'}));
 return {cases,brands};
}
export function startDemo(){
 const id=crypto.randomUUID();
 localStorage.setItem(prefix+id,JSON.stringify(seed()));
 window.location.assign('/?demo='+id);
}
export function demoChatLink(id){const d=demoId();return '/?chat='+encodeURIComponent(id)+(d?'&demo='+encodeURIComponent(d):'')}
export async function demoRequest(path,options={},id=demoId()){
 if(!id||!idOk.test(id))throw Error('Invalid demo session. Return to sign in and choose Try Demo.');
 const key=prefix+id;
 const state=JSON.parse(localStorage.getItem(key)||'null')||seed();
 const url=new URL(path,'https://demo.invalid');
 if(url.origin!=='https://demo.invalid')throw Error('Demo route not supported');
 const p=url.pathname,method=options.method||'GET',body=options.body||{};
 let result;
 const c=state.cases.find(x=>x.id===p.split('/')[4]||x.conversation_id===p.split('/')[4]||x.conversation_id===p.split('/')[3]);
 const brand=state.brands.find(x=>x.id===p.split('/')[4]);
 if(method==='GET'&&p==='/api/ops/metrics'){
  const resolved=state.cases.filter(x=>x.status==='RESOLVED').length;
  result={cases:state.cases.length,contacted:state.cases.filter(x=>x.conversation_id).length,resolved,rescue_actions:resolved,rescue_percent:Math.round(resolved/state.cases.length*100),avg_minutes:0};
 }else if(method==='GET'&&p==='/api/ops/cases'){
  result=state.cases.filter(x=>['status','reason'].every(k=>!url.searchParams.get(k)||x[k==='reason'?'reason_code':k]===url.searchParams.get(k)));
 }else if(method==='GET'&&p==='/api/ops/handoffs'){
  const items=state.cases.filter(x=>x.status==='HUMAN_REVIEW').map(x=>({...x,handoff_reason:'CUSTOMER_NEEDS_HUMAN'}));result={items,count:items.length};
 }else if(method==='GET'&&p==='/api/ops/brands'){result=state.brands;
 }else if(method==='PUT'&&brand&&p==='/api/ops/brands/'+brand.id){
  Object.assign(brand,{tone:body.tone,allowed_actions:JSON.stringify(body.allowed_actions),languages:JSON.stringify(body.languages)});result=brand;
 }else if(method==='POST'&&brand&&p.endsWith('/policies')){
  throw Error('Policy indexing requires signed-in live mode; no demo file was uploaded.');
 }else if(method==='GET'&&p==='/api/ops/anomalies'){
  result={notice:'Illustrative anomaly result — no model invoked',alerts:[{brand:'Sample Home',awb:'DEMO-1002',reasons:['HIGH_IDENTICAL_QUANTITY'],details:{identical_quantity:15}}]};
 }else if(method==='POST'&&p==='/api/ops/conversations'){
  const row=state.cases.find(x=>x.awb===body.awb);if(!row)throw Error('Sample shipment not found');
  if(!row.conversation_id){row.conversation_id='chat-'+row.id;row.status='IN_PROGRESS';say(row,'AGENT','Hello! This is a simulated delivery support chat. Try rescheduling or requesting a human.');add(row,'DEMO_CONVERSATION_STARTED');}
  result={conversation_id:row.conversation_id};
 }else if(c&&method==='GET'&&p.endsWith('/timeline')){result=c.timeline;
 }else if(c&&method==='GET'&&p.startsWith('/api/chat/')){result=c.chat;
 }else if(c&&method==='POST'&&p.endsWith('/takeover')){
  c.chat.mode=body.resume?'AI':'HUMAN';c.status=body.resume?'IN_PROGRESS':'HUMAN_REVIEW';c.chat.confirmation=null;add(c,body.resume?'DEMO_AI_RESUMED':'DEMO_HUMAN_HANDOFF');result={accepted:true};
 }else if(c&&method==='POST'&&p.endsWith('/notify')){result={accepted:false};
 }else if(c&&method==='POST'&&p.endsWith('/reconcile')){result={accepted:false};
 }else if(c&&method==='POST'&&p.endsWith('/resolution')){
  if(c.chat.mode!=='HUMAN')throw Error('Take over before proposing a resolution');
  propose(c,body.action,body.payload,body.keep_open);result={accepted:!!c.chat.confirmation};
 }else if(c&&method==='POST'&&p.endsWith('/messages')){
  const value=String(body.text||'').trim();if(!value||c.chat.mode==='CLOSED')throw Error('Conversation is closed or message is empty');
  if(p.startsWith('/api/ops/')){
   if(c.chat.mode!=='HUMAN')throw Error('Take over before replying');
   c.chat.confirmation=null;say(c,'HUMAN',value);
  }else{say(c,'CUSTOMER',value);customer(c,value)}
  result=c.chat;
 }else throw Error('This action is unavailable in the isolated demo.');
 localStorage.setItem(key,JSON.stringify(state));
 return JSON.parse(JSON.stringify(result));
 function propose(row,action,payload,keep=false){
  const b=state.brands.find(x=>x.name===row.brand);
  if(!JSON.parse(b.allowed_actions).includes(action)){say(row,'AGENT','The sample brand policy does not allow that action.');return}
  row.proposal={action,payload,keep};row.chat.confirmation=row.chat.mode==='HUMAN'?'human':action;row.chat.confirmation_revision=crypto.randomUUID();
  say(row,'AGENT','Simulated proposal: '+action+' '+JSON.stringify(payload)+'. Please confirm.');
  add(row,'DEMO_POLICY_ALLOWED');
 }
 function customer(row,v){
  const t=v.toLowerCase();
  if(row.chat.confirmation&&/^(yes\b|confirm\b|haan\b|हाँ)/i.test(t)){
   const pr=row.proposal;row.chat.confirmation=null;row.chat.confirmation_revision=null;delete row.proposal;
   add(row,'DEMO_TMS_WRITE_SIMULATED');say(row,'AGENT','Sample '+pr.action+' recorded in this browser only. No external TMS request was made.');
   if(!pr.keep){row.chat.mode='CLOSED';row.status='RESOLVED';add(row,'DEMO_CONVERSATION_CLOSED')}return
  }
  if(row.chat.confirmation&&/^no\b/i.test(t)){row.chat.confirmation=null;delete row.proposal;say(row,'AGENT','No change recorded. Please provide the corrected details.');return}
  if(/human|operator|person/i.test(t)){row.chat.mode='HUMAN';row.chat.confirmation=null;row.status='HUMAN_REVIEW';say(row,'AGENT','A sample human review has been requested.');add(row,'DEMO_HUMAN_HANDOFF');return}
  if(row.chat.mode==='HUMAN')return;
  const date=t.match(/\b\d{4}-\d{2}-\d{2}\b/)?.[0],slot=t.match(/\b(morning|afternoon|evening)\b/)?.[0];
  if(date&&slot){propose(row,'reattempt',{date,slot});return}
  if(/reschedul|tomorrow|delivery date|later/i.test(t)){say(row,'AGENT','For this scripted demo, enter a delivery date YYYY-MM-DD and morning, afternoon or evening.');return}
  if(/address/i.test(t)){say(row,'AGENT','For address changes in this demo, ask for a human and use the resolution form. Live contextual extraction is available through the real evaluation API.');return}
  say(row,'AGENT','This is a scripted preview, not Gemini. Try rescheduling with a date and time slot, or ask for a human.');
 }
}
