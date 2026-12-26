import re
import secrets
from fastapi import HTTPException
from ..config.settings import INTERNAL_TOKEN
from ..agents.local_parser import SAFE_WORDS

def authorize(token):
    if not INTERNAL_TOKEN or not secrets.compare_digest(token or "",INTERNAL_TOKEN):
        raise HTTPException(401)
def safe_intent_tokens(text):
    # No free-form customer text or identifiers sent to the model.
    return " ".join(w for w in re.findall(r"[a-z]+", text.casefold()) if w in SAFE_WORDS)
def validate_policy_text(text):
    if re.search(r"\b(?:\+?\d[\d -]{8,}\d|[\w.+-]+@[\w.-]+\.\w+)\b",text):
        raise HTTPException(400,"Remove personal information before upload")
