import {req} from '../../api/client';
export const setTakeover=(id,resume,token)=>req('/api/ops/conversations/'+id+'/takeover',{method:'POST',body:{resume}},token);
