import re
from .store import collection
from ..embeddings.gemini_embeddings import query_embedding
PATTERNS={
 "payment-mode":r"(?:no|never|not allowed|prohibit)\s+(?:prepaid|payment link|payment mode)",
 "rto":r"(?:no|never|prohibit)\s+(?:rto|returns)",
 "address":r"(?:no|never|prohibit)\s+address\s+(?:changes|updates)",
 "reattempt":r"(?:no|never|prohibit)\s+(?:reattempt|reschedule)"
}
def restrictions(documents):
    text=" ".join(documents).lower()
    return [action for action,pattern in PATTERNS.items() if re.search(pattern,text)]
def retrieve(intent,brand_id):
    col=collection(brand_id)
    count=col.count()
    if not count:return {"policy_refs":[],"restricted_actions":[]}
    # Local stored restrictions remain enforceable even if the embedding provider is down.
    # A storage failure still propagates and blocks an action; never silently bypass policy.
    stored=col.get(include=["documents"])
    all_docs=stored.get("documents") or []
    all_ids=stored.get("ids") or []
    if len(all_docs)!=count or len(all_ids)!=len(all_docs):
        raise RuntimeError("Policy index changed or incomplete")
    blocked=restrictions(all_docs)
    try:
        rec=col.query(query_embeddings=[query_embedding(intent)],n_results=min(count,5))
        ids=(rec.get("ids") or [[]])[0]
        docs=(rec.get("documents") or [[]])[0]
        ordered=sorted(zip(ids,docs),key=lambda pair: not bool(restrictions([pair[1]])))
        return {"policy_refs":[i for i,_ in ordered[:3]],"restricted_actions":blocked}
    except Exception:
        ordered=sorted(zip(all_ids,all_docs),key=lambda pair: not bool(restrictions([pair[1]])))
        return {"policy_refs":[i for i,_ in ordered[:3]],"restricted_actions":blocked,"policy_retrieval":"local_fallback"}
