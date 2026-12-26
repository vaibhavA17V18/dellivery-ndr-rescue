"""Explicit opt-in synthetic-only Gemini check; run from project root after deployment."""
import subprocess
SNIPPET='''
import json
from datetime import date
from app.llm.contextual import enabled
from app.agents.workflow import graph
from app.llm.classifier import classify
if not enabled():
    raise SystemExit('BLOCKED | Set GEMINI_API_KEY and CONTEXT_LLM_ENABLED=true in the AI container. No provider call sent.')
state={'text':'Please deliver the day after tomorrow around noon to my new home, Flat 5 Green Park, near Library, Pune 411041','today':date.today().isoformat(),'language':'en','brand_id':'','expected_field':'','reason_code':'CUSTOMER_NOT_REACHABLE','draft':{},'history':[{'actor':'AGENT','text':'How can I help with your delivery?'}],'model':classify}
r=graph.invoke(state)['result']
print('NLU source:',r.get('nlu_source'))
print('Intent:',r.get('intent'))
print('Extracted synthetic fields:',json.dumps({k:r[k] for k in ('date','slot','line1','landmark','city','pincode') if k in r}))
assert r.get('nlu_source')=='gemini_context','Live model unavailable or fallback used'
assert r.get('intent')=='combined' and r.get('pincode')=='411041' and r.get('slot')=='afternoon' and 'Green Park' in r.get('line1',''),'Context extraction failed'
state.update(text='No, make it evening instead',draft={'intent':'schedule','date':'2026-12-28','slot':'afternoon','awaiting_confirmation':'schedule'},history=[{'actor':'AGENT','text':'Confirm Monday afternoon?'}])
r=graph.invoke(state)['result']; print('Edited time:',r.get('slot'),'Source:',r.get('nlu_source'))
assert r.get('nlu_source')=='gemini_context' and r.get('intent')=='schedule' and r.get('slot')=='evening','Model did not understand correction'
print('PASS | Real Gemini contextual extraction and correction (synthetic data only)')
'''
if __name__=='__main__':
    raise SystemExit(subprocess.call(['docker','compose','exec','-T','ai-intelligence','python','-c',SNIPPET]))
