from functools import lru_cache
from ...clients.gemini import gemini
from ...config.settings import EMBEDDING_MODEL
def embedding(text):
    return gemini("embedContent",{"model":"models/"+EMBEDDING_MODEL,"content":{"parts":[{"text":text}]},"outputDimensionality":768},EMBEDDING_MODEL)["embedding"]["values"]
@lru_cache(maxsize=64)
def query_embedding(intent):
    # Only fixed intent labels are cached, not policy documents or personal text.
    return embedding(intent)
