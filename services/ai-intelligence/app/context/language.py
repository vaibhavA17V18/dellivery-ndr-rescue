"""Prefer explicit preference and actual message evidence; preserve the prior language on neutral slots."""
import re
SUPPORTED={"en","hi","hinglish","ta"}
_NAMES={"en":r"english|अंग्रेजी|அங்கிலம்","hi":r"hindi|हिंदी|हिन्दी|हिंदी में|இந்தி","ta":r"tamil|தமிழ்|தமிழில்","hinglish":r"hinglish|हिंग्लिश"}
def explicit_language(text):
    s=text.casefold().strip(" .!?")
    for lang,pattern in _NAMES.items():
        if re.fullmatch(pattern,s):return lang
        if re.search(rf"(?iu)(?:\b(?:speak|talk|reply|respond|chat|continue|switch|use|in)\b.{{0,25}}(?:{pattern})\b|(?:{pattern})\s*(?:me(?:in)?|mai|la|में|ல்|ல)\s*(?:baat|bat|bolo|bol|talk|pesu|प्लीज|बात|बोल|பேச)?|(?:{pattern})\s*(?:please|please speak|please reply|பேசுங்கள்|बात करो))",s):
            return lang
    return None

def select(text,local,previous,semantic=None,neutral=False):
    explicit=explicit_language(text)
    if explicit:return explicit
    if re.search(r"[\u0b80-\u0bff]",text):return "ta"
    if re.search(r"[\u0900-\u097f]",text):return "hi"
    if re.search(r"(?iu)\b(?:mujhe|mera|meri|mere|aap|hum|kal|aaj|haan|nahi|chahiye|subah|shaam|parso|dopahar|bhai|karo|karna|bhej|ghar|pata|hai|hoon|hain|wala)\b",text):return "hinglish"
    if re.search(r"(?iu)\b(?:naalai|nalai|inniku|kaalai|madhiyam|maalai|veetla|enakku|vendam|venum|pesu|vaanga|iruppen|anuppunga)\b",text):return "ta"
    if neutral and re.search(r"(?iu)\b(?:i live|my address|i am|please change|i want)\b",text):return "en"
    if neutral or re.fullmatch(r"(?iu)[\d\s.,-]+|yes|no|ok(?:ay)?|sure|correct|thanks|thank you",text.strip(" .!?")):
        return previous if previous in SUPPORTED else "en"
    if semantic in SUPPORTED and len(text.split())>=3:return semantic
    # English sentences override a regional default; a bare name/place does not.
    if re.search(r"(?iu)\b(?:i|my|we|please|can you|could you|would you|the delivery|deliver|tomorrow|today|what|when|where|address|reschedule)\b",text) and len(text.split())>=2:return "en"
    if len(text.split())<=3 and previous in SUPPORTED:return previous
    return local if local in SUPPORTED else (previous if previous in SUPPORTED else "en")
