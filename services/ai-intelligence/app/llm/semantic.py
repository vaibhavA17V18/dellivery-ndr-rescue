"""Local multilingual semantic matching. Raw customer text never goes to an external model."""
from functools import lru_cache
import threading
import os
import numpy as np

MODEL="sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2"
EXAMPLES={
 "schedule":["I won't be around until Monday, please come then","can you bring my parcel when I'm home","मुझे बाद में पार्सल चाहिए","நான் வீட்டில் இருக்கும்போது கொண்டு வாருங்கள்","kal ghar pe rahunga tab bhejna","naalai veetla iruppen appo kondu vaanga"],
 "address":["the courier went to the wrong place","I moved to another house","मेरा घर दूसरी जगह है","வீடு மாறிவிட்டேன்","mera ghar badal gaya hai","vera veetukku maaritten"],
 "refuse":["this parcel does not belong to me","I have no interest in accepting this order","यह सामान मेरा नहीं है","இந்த பொருள் என்னுடையது இல்லை","maine ye mangwaya hi nahi","enakku indha parcel vendam"],
 "prepaid":["I would prefer to settle the bill digitally","cash is not available can I use my phone to pay","मैं डिजिटल भुगतान करना चाहता हूँ","பணத்தை ஆன்லைனில் செலுத்த விரும்புகிறேன்","cash nahi hai phone se bhar du","kaasu illa online la kattalama"],
 "stop":["please leave me alone and do not contact me again","I no longer consent to receiving messages","मुझे फिर से संदेश मत भेजना","இனி எனக்கு செய்தி அனுப்பாதீர்கள்","mujhe dobara message mat karna","ini message anuppadheenga"],
 "refund":["give me my money back","I want a price reduction","मुझे पैसे वापस चाहिए","பணத்தை திருப்பிக் கொடுங்கள்"],
 "help":["let me speak to a real person","I need a member of your team","किसी इंसान से बात कराओ","ஒரு மனிதரிடம் பேச வேண்டும்"],
 "confirm":["that is correct go ahead","sounds good please proceed","ठीक है आगे बढ़ें","சரி தொடருங்கள்"],
 "deny":["that is incorrect please don't do that","I changed my mind","ऐसा मत कीजिए","அப்படி செய்ய வேண்டாம்"],
 "offtopic":["who will win the match","tell me today's weather","मौसम कैसा है","இன்று வானிலை எப்படி உள்ளது"]
}
LANG_EXAMPLES={
 "en":["Can you bring it when I return home?","I did not place this order","I need to change my delivery address"],
 "hinglish":["bhai ye mera parcel nahi hai","main kal ghar par rahunga","mere ghar ka pata badal gaya"],
 "ta":["naalai veetla iruppen","enakku indha parcel vendam","vera veetukku maaritten"]
}
_lock=threading.Lock()

@lru_cache(maxsize=1)
def encoder():
    from fastembed import TextEmbedding
    return TextEmbedding(model_name=MODEL,cache_dir=os.getenv("LOCAL_NLU_CACHE","/opt/nlu-model"),threads=2)

def scores(vector, prototypes):
    v=np.asarray(vector,dtype=float)
    v=v/max(float(np.linalg.norm(v)),1e-9)
    result={}
    for label,items in prototypes.items():
        a=np.asarray(items,dtype=float)
        a=a/np.maximum(np.linalg.norm(a,axis=1,keepdims=True),1e-9)
        result[label]=float(np.max(a@v))
    return result

def choose(values,min_score=.57,margin=.075):
    ranked=sorted(values,key=values.get,reverse=True)
    if not ranked:return None
    best=ranked[0];second=values[ranked[1]] if len(ranked)>1 else 0
    return best if values[best]>=min_score and values[best]-second>=margin else None

@lru_cache(maxsize=1)
def prototypes():
    groups={**EXAMPLES,**{"lang_"+k:v for k,v in LANG_EXAMPLES.items()}}
    labels=list(groups)
    vecs=list(encoder().embed([x for group in groups.values() for x in group]))
    offset=0;out={}
    for label in labels:
        length=len(groups[label]);out[label]=vecs[offset:offset+length];offset+=length
    return {k:v for k,v in out.items() if not k.startswith("lang_")},{k[5:]:v for k,v in out.items() if k.startswith("lang_")}

def classify_local(text):
    if len(text.strip())<4:return {}
    try:
        with _lock:
            intents,langs=prototypes()
            vec=next(iter(encoder().embed([text])))
        return {"intent":choose(scores(vec,intents)), "language":choose(scores(vec,langs),.58,.09)}
    except Exception:
        # No raw message, model error content or personal data in logs.
        return {}
