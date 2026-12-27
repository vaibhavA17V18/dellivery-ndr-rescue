import {demoId,demoRequest} from './demo.js';
export const req=async(path,options={},token='')=>{
 if(demoId())return demoRequest(path,options);
 const headers={...(token?{'X-Ops-Token':token}:{}),...(options.body instanceof FormData?{}:{'Content-Type':'application/json'}),...(options.headers||{})};
 const r=await fetch(path,{...options,headers,body:options.body instanceof FormData?options.body:options.body?JSON.stringify(options.body):undefined});
 if(!r.ok)throw Error('Request failed ('+r.status+')');
 return r.json();
};
