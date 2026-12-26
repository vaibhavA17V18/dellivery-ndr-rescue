import React from 'react';
export default function Metrics({metrics}){
 return <div className="metrics">{[['cases','NDR cases'],['contacted','Contacted'],['resolved','Closed / resolved'],['rescue_actions','Rescue actions'],['rescue_percent','Rescue action %'],['avg_minutes','Avg. minutes']].map(([k,v])=><div key={k}><small>{v}</small><strong>{metrics[k]??'—'}{k==='rescue_percent'?'%':''}</strong></div>)}</div>;
}
