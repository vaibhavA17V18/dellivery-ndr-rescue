import React,{useState} from 'react';
import {req} from '../../api/client';
const initial={line1:'',landmark:'',city:'',pincode:'',date:'',slot:'afternoon'};
export default function ResolutionForm({id,data,token,refresh,onMode}){
 const [action,setAction]=useState('address'),[values,setValues]=useState(initial),[keep,setKeep]=useState(false),[busy,setBusy]=useState(false),[status,setStatus]=useState('');
 const field=(name,label,type='text')=><label key={name}>{label}<input required value={values[name]} type={type} maxLength={name==='pincode'?6:120} onChange={e=>setValues({...values,[name]:e.target.value})}/></label>;
 async function call(path,body){setBusy(true);setStatus('');try{
    const r=await req('/api/ops/conversations/'+id+'/'+path,{method:'POST',body},token);
    setStatus(r.accepted===false?'Not permitted or policy needs review. No write was made.':path==='resolution'?'Proposal sent. Waiting for customer confirmation.':'Verification checked; see conversation.');
    await refresh();onMode?.();
 }catch(e){setStatus(e.message+' — check the current case and timeline.');await refresh()}finally{setBusy(false)}}
 if(data.mode!=='HUMAN')return null;
 return <div className="resolution-panel">
 <strong>Resolve this NDR</strong>
 {data.write_pending?<><p>TMS update is unconfirmed. Keep this case open. Verify the original action before doing anything else.</p><button disabled={busy} onClick={()=>call('reconcile',{})}>Verify TMS update (read only)</button></>:data.confirmation==='human'?<p>Waiting for the customer to approve the proposed resolution. Sending another operator message withdraws this proposal.</p>:
 <form onSubmit={e=>{e.preventDefault();const payload=action==='address'?{line1:values.line1,landmark:values.landmark,city:values.city,pincode:values.pincode}:action==='reattempt'?{date:values.date,slot:values.slot}:action==='payment-mode'?{mode:'prepaid'}:{};call('resolution',{action,payload,keep_open:keep&&action==='address'})}}>
 <label>Recovery action<select value={action} onChange={e=>{setAction(e.target.value);setStatus('')}}><option value="address">Correct address</option><option value="reattempt">Reschedule delivery</option><option value="rto">Request return / RTO</option><option value="payment-mode">Request prepaid payment link</option></select></label>
 {action==='address'&&<>{field('line1','Street / house address')}{field('landmark','Landmark')}{field('city','City')}{field('pincode','Pincode')}<label className="check"><input type="checkbox" checked={keep} onChange={e=>setKeep(e.target.checked)}/>Keep conversation open after verified address update (another action is needed)</label></>}
 {action==='reattempt'&&<>{field('date','Delivery date','date')}<label>Time slot<select value={values.slot} onChange={e=>setValues({...values,slot:e.target.value})}>{['morning','afternoon','evening'].map(x=><option key={x}>{x}</option>)}</select></label></>}
 {action==='rto'&&<p>Return request, not a guaranteed refund. Customer must confirm.</p>}
 {action==='payment-mode'&&<p>Initiates prepaid payment only; does not confirm payment.</p>}
 <button disabled={busy}>Send proposal for customer confirmation</button></form>}
 {status&&<p role="status">{status}</p>}
 </div>;
}
