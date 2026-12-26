import hashlib
from functools import lru_cache
from ...config.settings import CHROMA_PATH
@lru_cache(maxsize=1)
def client():
    import chromadb
    return chromadb.PersistentClient(path=CHROMA_PATH)
def collection(brand):
    return client().get_or_create_collection("brand_"+hashlib.sha256(brand.encode()).hexdigest()[:40])
