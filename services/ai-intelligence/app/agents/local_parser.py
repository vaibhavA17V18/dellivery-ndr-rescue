"""Local NLU, deterministic rules first, optional pretrained LLM for ambiguous intent."""
import re
from datetime import date, timedelta

INTENTS = {
    "stop": r"\b(stop|unsubscribe|opt[ -]?out)\b|मैसेज बंद|संदेश बंद|நிறுத்து|வேண்டாம் மெசேஜ்",
    "refund": r"refund|discount|cashback|रिफंड|छूट|पैसे वापस|தள்ளுபடி|பணம் திரும்ப",
    "abuse": r"\b(fuck|idiot|bitch|asshole|chutiya|madarchod|bhosdike)\b|चूतिया|गाली|போடா",
    "refuse": r"not mine|not ordered|did.?n.t order|never ordered|cancel|refus|don.?t want|return it|mera nahi|nahi chahiye|order nahi|नहीं चाहिए|नहीं किया|मेरा नहीं|வேண்டாம்|ஆர்டர் செய்யவில்லை|என்னுடையது இல்லை",
    "confirm": r"^(yes|y|ok|okay|sure|go ahead|yes please|that is correct|yes that is correct|yes it is correct|please proceed|yes go ahead|haan sahi hai|haan kar do|ha kar do|haan bilkul|हाँ सही है|हाँ कर दो|சரி செய்யுங்கள்|haan|han|ha|ji|sahi|correct|confirm|हाँ|हां|जी|ठीक है|ஆம்|சரி|ஆமாம்)[.! ]*$",
    "deny": r"^(no|nahi|nahin|नहीं|இல்லை)[.! ]*$",
    "prepaid": r"prepaid|payment link|pay online|upi|online payment|ऑनलाइन|पेमेंट|பணம்.*ஆன்லைன்|ஆன்லைன்",
    "schedule": r"tomorrow|today|day after|next day|\b(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b|naalai|nalai|inniku|kaalai|madhiyam|maalai|morning|afternoon|evening|kal|parso|aaj|subah|shaam|dopahar|कल|आज|परसों|सुबह|दोपहर|शाम|நாளை|இன்று|காலை|மதியம்|மாலை|நாளை மறுநாள்|reattempt|reschedule|deliver|\d{4}-\d{2}-\d{2}",
    "address": r"address|landmark|pincode|pin code|flat|house|near|road|street|gali|\bpata\b|गलत पता|पता|लैंडमार्क|முகவரி|அருகில்|\b\d{6}\b",
    "help": r"human|agent|operator|customer care|support|इंसान|மனிதர்",
    "offtopic": r"weather|cricket|joke|politics|movie|recipe|मौसम|क्रिकेट|வானிலை",
}
SAFE_WORDS=set(("stop unsubscribe opt out refund discount cashback not mine ordered order cancel refuse return "
"yes no ok okay sure confirm correct delivery deliver tomorrow today day after morning afternoon evening "
"prepaid payment link pay online upi address landmark pincode human help support kal parso aaj haan nahi "
"subah shaam dopahar mera chahiye order").split())
def language(text, previous="en"):
    if re.search(r"[\u0b80-\u0bff]",text): return "ta"
    if re.search(r"[\u0900-\u097f]",text): return "hi"
    if re.search(r"\b(kal|aaj|haan|nahi|chahiye|subah|shaam|parso|mera|bhai)\b",text,re.I): return "hinglish"
    return previous if previous in ("hi","ta","hinglish") and len(text.split())<=2 else "en"

def local_parse(text, today, previous="en"):
    # Normalize common label/date typos without altering address values.
    text=re.sub(r"\b(?:tommorow|tomorow|tommorrow|tommoroww)\b","tomorrow",text,flags=re.I)
    text=re.sub(r"\b(?:landamark|landamrk|landmak|landmrk|landmakr)\b","landmark",text,flags=re.I)
    text=re.sub(r"\b(?:picode|pincod)\b","pincode",text,flags=re.I)
    text=re.sub(r"\b(?:rescdule|rescedule|reshedule|reschdule)\b","reschedule",text,flags=re.I)
    s=text.casefold().strip()
    result={"intent":"unknown","language":language(text,previous)}
    if re.search(r"(?iu)\b(?:stop asking|stop repeating|don't stop|do not stop|dont stop)\b",s):
        return {"intent":"unknown","language":result["language"]}
    for intent, pattern in INTENTS.items():
        if re.search(pattern,s,re.I): result["intent"]=intent;break
    if result["intent"] != "stop" and re.search(r"\b(?:do not|don't|dont|never|not)\s+(?:cancel|return|reschedule|switch|change|send a payment link)\b",s):
        return {"intent":"deny","language":result["language"]}
    if result["intent"] in {"unknown","address","schedule"} and re.search(r"\b(?:same|existing|current|old)\s+address\b|\breschedule only\b|\bno (?:address change|change to (?:my |the )?address)\b",s):
        result["intent"]="schedule";result["existing_address_only"]=True
    if result["intent"] == "schedule" and re.search(r"\b(?:not|cannot|can't|don't|won't)\b.*(?:tomorrow|today|morning|afternoon|evening)",s):
        return {"intent":"deny","language":result["language"]}
    pin=re.search(r"\b\d{6}\b",s)
    if pin:result["pincode"]=pin.group()
    exact=re.search(r"\b\d{4}-\d{2}-\d{2}\b",s)
    if exact:result["date"]=exact.group()
    else:
        for pattern,offset in [(r"day after tomorrow|parso|परसों|நாளை மறுநாள்",2),(r"tomorrow|naalai|nalai|\bkal\b|कल|நாளை",1),(r"today|inniku|aaj|आज|இன்று",0)]:
            if re.search(pattern,s):result["date"]=(today+timedelta(days=offset)).isoformat();break
    if "date" not in result:
        named=re.search(r"\b(?:next\s+)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\b",s)
        if named:
            index=("monday","tuesday","wednesday","thursday","friday","saturday","sunday").index(named.group(1))
            offset=(index-today.weekday())%7
            if offset==0 and named.group(0).startswith("next "):offset=7
            result["date"]=(today+timedelta(days=offset)).isoformat()
        elif re.search(r"\bnext day\b",s):result["date"]=(today+timedelta(days=1)).isoformat()
    for pattern,slot in [(r"morning|kaalai|subah|सुबह|காலை","morning"),(r"afternoon|madhiyam|dopahar|दोपहर|மதியம்","afternoon"),(r"evening|maalai|shaam|शाम|மாலை","evening")]:
        if re.search(pattern,s):result["slot"]=slot;break
    # Extract labeled fields up to the next label, even without commas.
    labels=r"address|line1|landmark|city|pincode|pin code|पता|लैंडमार्क|शहर|முகவரி|அருகில்|நகரம்"
    fields={"address":"line1","line1":"line1","पता":"line1","முகவரி":"line1",
            "landmark":"landmark","लैंडमार्क":"landmark","அருகில்":"landmark",
            "city":"city","शहर":"city","நகரம்":"city","pincode":"pincode","pin code":"pincode"}
    pattern=rf"(?<!\w)({labels})\s*[:=]\s*(.*?)(?=(?:[,;\n]\s*|\s+)(?:{labels})\s*[:=]|$)"
    for m in re.finditer(pattern,text,re.I|re.S):
        field=fields[m.group(1).casefold()]
        value=m.group(2).strip(" ,;\n")
        if field=="pincode":
            if re.fullmatch(r"\d{6}",value):result[field]=value
        elif value:result[field]=value[:240]
    if "landmark" not in result:
        m=re.search(r"(?<!\w)near\s+([^,;\n]+?)(?=\s+(?:city|pincode|pin code)\s*[:=]|$|[,;\n])",text,re.I)
        if m:result["landmark"]=m.group(1).strip()[:240]
    if "slot" not in result:
        clock=re.search(r"\b(1[0-2]|[1-9])(?::[0-5]\d)?\s*(am|pm)\b",s)
        if clock:
            hour=int(clock.group(1))%12+(12 if clock.group(2)=="pm" else 0)
            if 6<=hour<12:result["slot"]="morning"
            elif 12<=hour<17:result["slot"]="afternoon"
            elif 17<=hour<21:result["slot"]="evening"
    # A date/time and a destination are not mutually exclusive. Keep both as a draft.
    # An address mentioned in a scheduling request might be the existing address, not an edit.
    if result["intent"]=="schedule" and not result.get("existing_address_only") and ("date" in result or "slot" in result or re.search(r"\b(?:reschedule|reattempt|schedule)\b",s)) and (pin or any(f in result for f in ("line1","landmark","city"))):
        result["intent"]="combined"
        if "line1" not in result and pin:
            # Capture the literal location after a clock, never the customer's introduction.
            tail=re.search(r"(?iu)\b(?:am|pm)\s+(?:at|to)\s+(.+?)(?<!\d)\d{6}(?!\d)\s*[.!]?$",text)
            if tail:
                location=tail.group(1).strip(" ,;-–")
                # A candidate is subsequently validated; it is not authoritative DB data.
                if location:result["address_candidate"]=location[:120]
    elif result["intent"]=="schedule" and pin and not result.get("existing_address_only"):
        result["intent"]="address"
    if result["intent"]=="unknown" and any(k in result for k in ("line1","landmark","city","pincode")):
        result["intent"]="address"
    if result["intent"]=="combined" and re.search(r"(?iu)\b(?:new address|change (?:my |the )?address|correct (?:my |the )?address)\b",text):result["explicit_address_change"]=True
    return result
