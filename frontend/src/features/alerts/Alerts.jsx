import React from 'react';
export default function Alerts({scan,alerts}){return <section className="settings"><button onClick={scan}>Run anomaly scan</button><p>Flags unusual brand-level NDR volume for human review, not delivery failure rates.</p>{alerts.map((a,i)=><div key={i} className="event"><b>{a.brand}</b><p>{a.count} events · anomaly score {a.score}</p></div>)}</section>;}
