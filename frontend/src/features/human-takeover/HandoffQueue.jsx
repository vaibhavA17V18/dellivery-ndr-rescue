import React,{useState,useEffect} from 'react';
import {req} from '../../api/client';

const explanations={
 ANOMALY_CUSTOMER_DISPUTED:'Customer disputed an unusual shipment — review order details',
 UNSUPPORTED_ORDER_CHANGE:'Customer requested a change not supported by the TMS',
 CUSTOMER_NEEDS_HUMAN:'Customer requested a human',
 REPEATED_CLARIFICATION:'Agent could not understand repeated replies',
 REPEATED_INVALID_ADDRESS:'Address information still unclear',
 REPEATED_INVALID_PINCODE:'Repeated unserviceable pincodes',
 REPEATED_INVALID_SLOT:'Delivery date or slot requires review',
 TMS_WRITE_REJECTED:'TMS rejected the update — operator review required',
 TMS_WRITE_UNCONFIRMED:'TMS update not confirmed — verify before retrying',
 PINCODE_CHECK_UNAVAILABLE:'Pincode verification unavailable',
 AI_UNAVAILABLE:'AI service could not respond',
 LANGUAGE_REVIEW:'Language needs operator support',
 BRAND_POLICY_REVIEW:'Brand policy requires operator review',
 OPERATOR_REVIEW:'Human review requested'
};

export default function HandoffQueue({token,onReview}){
 const [queue,setQueue]=useState({count:0,items:[]}),[error,setError]=useState('');
 useEffect(()=>{
  let live=true,busy=false;
  const load=async()=>{
   if(busy)return;busy=true;
   try{const response=await req('/api/ops/handoffs',{},token);if(live){setQueue(response);setError('')}}
   catch(e){if(live)setError(e.message)}
   finally{busy=false}
  };
  load();const timer=setInterval(load,5000);
  return()=>{live=false;clearInterval(timer)};
 },[token]);
 if(error)return <div role="status" className="error">Human review queue unavailable. {error}</div>;
 if(!queue.count)return null;
 return <section aria-live="polite" style={{background:'#fff4df',color:'#7c2d12',border:'2px solid #ea580c',borderRadius:12,padding:16,marginBottom:18}}>
  <strong style={{fontSize:18}}>⚠ {queue.count} {queue.count===1?'case needs':'cases need'} human attention</strong>
  <p>AI paused. Review the conversation and its timeline before taking action.</p>
  {queue.items.slice(0,5).map(c=><div key={c.id} style={{display:'flex',alignItems:'center',justifyContent:'space-between',gap:12,padding:'8px 0',borderTop:'1px solid #fdba74'}}>
   <div><strong>{c.brand} · {c.awb}</strong><div>{explanations[c.handoff_reason]||'Operator review required'}</div></div>
   <button onClick={()=>onReview(c)}>Review chat</button>
  </div>)}
  {queue.count>5&&<p>Showing first five. Select Human Review in the case filters to see the rest.</p>}
 </section>;
}
