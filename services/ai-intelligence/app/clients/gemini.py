import httpx
from ..config.settings import GEMINI_KEY

def gemini(operation,payload,model):
    if not GEMINI_KEY:raise RuntimeError("Gemini not configured")
    with httpx.Client(timeout=12) as client:
        r=client.post(f"https://generativelanguage.googleapis.com/v1beta/models/{model}:{operation}",headers={"x-goog-api-key":GEMINI_KEY},json=payload)
        r.raise_for_status()
        return r.json()
