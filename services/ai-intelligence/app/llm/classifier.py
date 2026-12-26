from ..clients.gemini import gemini
from ..config.settings import LLM_MODEL
from ..prompts.classification import classification_prompt

def classify(safe):
    try:
        result=gemini("generateContent",{"contents":[{"parts":[{"text":classification_prompt(safe)}]}],"generationConfig":{"temperature":0.0,"maxOutputTokens":32}},LLM_MODEL)
        return result["candidates"][0]["content"]["parts"][0]["text"].strip().lower()
    except Exception:
        return "unknown"
