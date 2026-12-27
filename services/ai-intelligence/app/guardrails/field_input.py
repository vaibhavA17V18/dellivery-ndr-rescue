"""Conservative address-slot validation; never treat chat acknowledgements as locations."""
import re

_CHAT = re.compile(r"(?iu)(?:\b(?:bro|buddy|dude|thanks|thank you|please help|already told|already sent|i told you(?: already)?|i (?:did|do|have|had|am|was|will|can|cannot|don't|dont)|you (?:did|do|have|said|keep|are|can|should)|what (?:now|next|to|should|do|is|about)|then what|why|how (?:do|can|should)|not working|again and again|same question|human|operator)\b|^(?:done|ok(?:ay)?|yes|no|sure|correct|fine|great|hello|hi|hey|sorry|haan|nahi|sahi|bas|ho gaya|kar diya|ठीक है|हाँ|नहीं|हो गया|சரி|ஆமாம்|இல்லை)[.! ]*$|क्या करूं|फिर क्या|என்ன செய்வது)")
_LABEL = re.compile(r"(?iu)\b(?:address|line1|landmark|landamark|city|pincode|picode|pin code)\s*[:=]")

def conversation_only(text):
    return bool(_CHAT.search(text.strip()))

def valid_address_value(field, value):
    value=value.strip(" ,;")
    if field == "pincode":
        return bool(re.fullmatch(r"[0-9]{6}", value))
    if field not in {"line1","landmark","city"}:
        return False
    if not 2 <= len(value) <= 120 or not any(c.isalpha() for c in value):
        return False
    if any(c in value for c in ("@",":","?","!","\n")) or "http" in value.lower() or _LABEL.search(value) or conversation_only(value):
        return False
    if re.search(r"(?iu)^(?:pin(?:\s*code)?|picode|address|landmark|city)\b",value) or re.search(r"(?<!\d)\d{6}(?!\d)",value):
        return False
    if field=="city" and any(c.isdigit() for c in value):
        return False
    return True

def expected_value(field, text):
    """Strip common conversational lead-ins, not meaningful address content."""
    value=text.strip(" ,;")
    value=re.sub(r"(?iu)^(?:it(?:'s| is)|the (?:city|landmark|address) is|my (?:new )?address is|i live (?:at|in)|i am (?:at|in)|near|it's near)\s+","",value)
    value=re.sub(r"(?iu)^(?:mera (?:naya )?pata(?: hai)?|mere ghar ka pata(?: hai)?|main (?:rehta|rehti) hoon|city hai|shahar hai|landmark hai|मेरा पता है|शहर है|मेरे घर का पता|என் முகவரி|நகரம்)\s*[:=]?\s+","",value)
    if field=="pincode":
        value=re.sub(r"(?iu)^(?:my )?(?:pin(?:\s*code)?|picode)\s*(?:is\s*)?[:=]?\s*","",value)
    return value if valid_address_value(field,value) else None

def natural_address(text):
    """Extract only clearly identifiable fields; ask for missing ones later."""
    out={}
    pin=re.search(r"(?<!\d)(\d{6})(?!\d)",text)
    if pin:out["pincode"]=pin.group(1)
    # Comma-separated natural address with an explicit landmark and a trailing city.
    # Do not invent a city or treat an arbitrary sentence as a street.
    parts=[x.strip() for x in re.split(r"[,;\n]",text) if x.strip()]
    if len(parts)>=3 and re.search(r"(?iu)^(?:flat|house|building|plot|door|room|\d|my (?:new )?address is|i live at)",parts[0]):
        line=expected_value("line1",parts[0])
        if line:out["line1"]=line
        for part in parts[1:]:
            if re.match(r"(?iu)^(?:near|opposite|next to)\s+",part):
                mark=re.sub(r"(?iu)^(?:near|opposite|next to)\s+","",part)
                if valid_address_value("landmark",mark):out["landmark"]=mark
        if "landmark" in out and pin:
            tail=re.sub(r"\b\d{6}\b","",parts[-1]).strip(" ,;")
            if valid_address_value("city",tail) and not re.search(r"(?iu)^(?:near|opposite|next to)\b",tail):
                out["city"]=tail
    return out

def needs_human(text):
    # Require an actual human request, not ordinary frustration or a follow-up question.
    if re.search(r"(?iu)\b(?:no need|do not|don't|dont|no human|not a human)\b",text):return False
    return bool(re.search(r"(?iu)\b(?:speak|talk|connect|transfer|escalate)\b.{0,45}\b(?:human|person|operator|agent|support|team|somebody|someone)\b|\b(?:real person|human agent|human please|customer care please)\b|^(?:human|operator|agent|customer care)[.! ]*$|किसी इंसान से|इंसान से बात|ऑपरेटर से बात|மனிதரிடம்|மனிதருடன் பேச",text))

def followup(text):
    return bool(re.search(r"(?iu)\b(?:then what|what (?:now|next|should i do|to now)|you keep asking|already told you|i told you already|not working|done i did|already sent|what happened|any update|status of (?:my|the)|where is my parcel|kab aayega|kya hua|ab kya)\b|अब क्या|क्या हुआ|என்ன செய்வது",text))
