import React,{useState} from 'react';
import Brand from '../../components/Brand';
import {startDemo} from '../../api/demo';
import {req} from '../../api/client';
export default function Login({draft,setDraft,setToken}){
 const [awb,setAwb]=useState(''),[key,setKey]=useState(''),[error,setError]=useState(''),[busy,setBusy]=useState(false);
 async function liveTest(e){
  e.preventDefault();setBusy(true);setError('');
  try{
   const r=await req('/api/eval/conversations',{method:'POST',body:{awb:awb.trim(),tms_api_key:key.trim()}});
   if(!r.conversation_id)throw Error('No conversation returned');
   setKey('');location.assign('/?chat='+encodeURIComponent(r.conversation_id));
  }catch(e){setError(e.message+' — confirm the evaluation API is enabled and the shipment belongs to your authorized sandbox.');}finally{setBusy(false)}
 }
 return <main className="login"><section><Brand/><h1>Operations console</h1><p>Sign in with your operator access token.</p><form onSubmit={e=>{e.preventDefault();setToken(draft)}}><input type="password" value={draft} onChange={e=>setDraft(e.target.value)} placeholder="Operator token" required autoComplete="off"/><button>Open console</button></form>
 <hr style={{border:0,borderTop:'1px solid #dbe4e8',marginTop:22}}/><p>Unable to find an access token in the README? Use this button to explore the same console interface with isolated sample data.</p><button className="secondary" style={{width:'100%'}} onClick={()=>{try{startDemo()}catch(e){setError('Demo cannot start: browser storage is unavailable.')}}}>Try Demo</button><small style={{marginTop:8}}>Demo is simulated; it does not access the real operator environment or write to the TMS.</small>
 <details style={{marginTop:20}}><summary>Live evaluator test (TMS sandbox key)</summary><p>Run the actual AI and TMS recovery flow for a shipment in your authorized sandbox without the operator token. Changes may be written to that sandbox after confirmation.</p><form onSubmit={liveTest}><input placeholder="Sandbox shipment AWB" aria-label="Sandbox shipment AWB" value={awb} onChange={e=>setAwb(e.target.value)} required/><input type="password" placeholder="TMS sandbox API key" aria-label="TMS sandbox API key" value={key} onChange={e=>setKey(e.target.value)} required autoComplete="off"/><button disabled={busy}>{busy?'Opening…':'Start live evaluator chat'}</button></form></details>
 {error&&<p className="error" role="alert">{error}</p>}</section></main>;
}
