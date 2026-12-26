import {useEffect,useRef} from 'react';
export function usePolling(callback,interval,enabled,deps){
 const latest=useRef(callback);
 latest.current=callback;
 useEffect(()=>{if(!enabled)return;const run=()=>latest.current();run();const timer=setInterval(run,interval);return()=>clearInterval(timer)},[enabled,interval,...deps]);
}
