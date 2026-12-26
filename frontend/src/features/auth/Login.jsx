import React from 'react';
import Brand from '../../components/Brand';
export default function Login({draft,setDraft,setToken}){
 return <main className="login"><section><Brand/><h1>Operations console</h1><p>Sign in with your operator access token.</p><form onSubmit={e=>{e.preventDefault();setToken(draft)}}><input type="password" value={draft} onChange={e=>setDraft(e.target.value)} placeholder="Operator token" required/><button>Open console</button></form></section></main>;
}
