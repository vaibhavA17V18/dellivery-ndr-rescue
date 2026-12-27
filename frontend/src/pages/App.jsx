import React,{useState,useEffect} from 'react';
import {req} from '../api/client';
import {demoId} from '../api/demo';
import {usePolling} from '../hooks/usePolling';
import Brand from '../components/Brand';
import Chat from '../features/customer-chat/Chat';
import Login from '../features/auth/Login';
import RecoveryWorkspace from '../features/ops-console/RecoveryWorkspace';
import BrandPolicies from '../features/brand-management/BrandPolicies';
import Alerts from '../features/alerts/Alerts';
import HandoffQueue from '../features/human-takeover/HandoffQueue';
function App(){
 const chatId=new URLSearchParams(location.search).get('chat');
 const demo=demoId();
 const [token,setToken]=useState(demo?'browser-demo':''),[draft,setDraft]=useState(''),[metrics,setMetrics]=useState({}),[cases,setCases]=useState([]),[brands,setBrands]=useState([]),[status,setStatus]=useState(''),[reason,setReason]=useState(''),[page,setPage]=useState(0),[selected,setSelected]=useState(null),[timeline,setTimeline]=useState([]),[err,setErr]=useState(''),[nav,setNav]=useState('cases'),[loading,setLoading]=useState(false),[brandId,setBrandId]=useState(''),[tone,setTone]=useState('friendly'),[actions,setActions]=useState(['reattempt','address','payment-mode','rto','opt-out']),[langs,setLangs]=useState(['en','hi','hinglish','ta']),[policyFile,setPolicyFile]=useState(null),[notice,setNotice]=useState(''),[alerts,setAlerts]=useState([]);
 const refresh=async(t=token)=>{try{const [m,c,b]=await Promise.all([req('/api/ops/metrics',{},t),req('/api/ops/cases?'+new URLSearchParams({status,reason,page}),{},t),req('/api/ops/brands',{},t)]);setMetrics(m);setCases(c);setBrands(b);setErr('')}catch(e){setErr(e.message)}};
 usePolling(refresh,5000,Boolean(token),[token,status,reason,page]);
 useEffect(()=>{if(!selected)return;let live=true;const f=()=>req('/api/ops/cases/'+selected.id+'/timeline',{},token).then(x=>live&&setTimeline(x)).catch(()=>{});f();const t=setInterval(f,5000);return()=>{live=false;clearInterval(t)}},[selected?.id,token]);
 if(chatId)return <main className="customerpage"><Brand/>{demo&&<div className="notice">Demo simulation · No live AI or external TMS writes.</div>}<Chat id={chatId}/></main>;
 if(!token)return <Login draft={draft} setDraft={setDraft} setToken={setToken}/>;
 async function open(c){setSelected(c);setTimeline([]);if(c.conversation_id)return;setLoading(true);try{const result=await req('/api/ops/conversations',{method:'POST',body:{awb:c.awb}},token);setSelected({...c,conversation_id:result.conversation_id});await refresh()}catch(e){setErr(e.message)}finally{setLoading(false)}}
 function chooseBrand(val){setBrandId(val);const b=brands.find(x=>x.id===val);if(b){setTone(b.tone);setActions(b.allowed_actions?JSON.parse(b.allowed_actions):['reattempt','address','payment-mode','rto','opt-out']);setLangs(b.languages?JSON.parse(b.languages):['en','hi','hinglish','ta']);}}
 async function saveBrand(){try{await req('/api/ops/brands/'+brandId,{method:'PUT',body:{tone,languages:langs,allowed_actions:actions}},token);setNotice('Configuration saved');refresh()}catch(e){setErr(e.message)}}
 async function upload(){if(!policyFile||!brandId)return;try{const f=new FormData();f.append('file',policyFile);const a=await req('/api/ops/brands/'+brandId+'/policies',{method:'POST',body:f},token);setNotice('Indexed '+a.indexed+' policy chunks');await refresh()}catch(e){await refresh();setErr(e.message)}}
 async function scan(){try{const a=await req('/api/ops/anomalies',{},token);setAlerts(a.alerts||[]);setNotice((a.notice||'Anomaly scan completed')+(a.coverage?' | '+a.coverage.shipments+' shipments, quantity available for '+a.coverage.quantity_available:''))}catch(e){setErr(e.message)}}
 return <div className="shell"><aside><Brand/><div className="nav">{[['cases','Recovery cases'],['brands','Brand policies'],['alerts','Anomaly alerts']].map(([k,v])=><button key={k} className={nav===k?'active':''} onClick={()=>{setNav(k);setNotice('')}}>{v}</button>)}</div><button className="logout" onClick={()=>{if(demo){location.assign('/');return}setToken('');setDraft('')}}>Sign out</button></aside>
 <main>{demo&&<div className="notice" role="status"><strong>Public demo — simulated data.</strong> Same console interface; changes stay in this browser. No live AI, WhatsApp or TMS requests. Sign out for live access.</div>}<header><div><h1>{nav==='cases'?'Recovery workspace':nav==='brands'?'Brand policies':'Anomaly alerts'}</h1><p>Failed delivery operations</p></div><button className="secondary" onClick={()=>refresh()}>Refresh</button></header>{err&&<div className="error">{err} <button onClick={()=>setErr('')}>Dismiss</button></div>}{notice&&<div className="notice">{notice}</div>}
 <HandoffQueue token={token} onReview={c=>{setNav('cases');setStatus('HUMAN_REVIEW');setReason('');setPage(0);open(c)}}/>
 {nav==='cases'&&<RecoveryWorkspace metrics={metrics} status={status} setStatus={setStatus} reason={reason} setReason={setReason} page={page} setPage={setPage} cases={cases} selected={selected} open={open} loading={loading} timeline={timeline} token={token} refresh={refresh} setNotice={setNotice} setErr={setErr}/>}
 {nav==='brands'&&<BrandPolicies brandId={brandId} chooseBrand={chooseBrand} brands={brands} tone={tone} setTone={setTone} actions={actions} setActions={setActions} langs={langs} setLangs={setLangs} saveBrand={saveBrand} setPolicyFile={setPolicyFile} policyFile={policyFile} upload={upload}/>}
 {nav==='alerts'&&<Alerts scan={scan} alerts={alerts}/>}
 </main></div>;
}

export default App;
