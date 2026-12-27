import re
from .store import collection
from ..embeddings.gemini_embeddings import query_embedding
ACTION_TERMS={
 "payment-mode":r"(?:prepaid|payment links?|payment mode|cod.to.prepaid)",
 "rto":r"(?:rto|returns?|cancell?ations?|cancell?ing)",
 "address":r"(?:address (?:changes?|updates?|corrections?|modifications?)|chang(?:e|ing) (?:the |delivery )?address)",
 "reattempt":r"(?:reattempts?|reschedul\w*|delivery (?:date|slot) changes?)",
}
def restrictions(documents):
    # Recognize restrictions in both word orders, scoped to a sentence.
    blocked=set()
    for doc in documents:
        for sentence in re.split(r"[.!;\n]",doc.lower()):
            for action,term in ACTION_TERMS.items():
                negative=r"(?:no(?!\s+more\s+than)|never|prohibit\w*|forbid\w*|not allowed|not permitted|not supported|cannot|must not|may not|do not|disallow\w*|not authorize\w*)"
                if re.search(negative+r"[^.!;]{0,35}"+term, sentence) or re.search(term+r"[^.!;]{0,45}"+r"(?:not allowed|not permitted|not supported|prohibited|forbidden|disallowed|must not|cannot)",sentence):
                    blocked.add(action)
    return sorted(blocked)
QUERY={"address":"delivery address correction changes serviceability restrictions",
       "schedule":"delivery date slot rescheduling reattempt restrictions",
       "prepaid":"COD prepaid payment link policy", "refuse":"return to origin cancellation refusal policy",
       "combined":"address and delivery slot changes policy","confirm":"delivery action restrictions and approvals"}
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
        rec=col.query(query_embeddings=[query_embedding(QUERY.get(intent, "delivery policy restrictions"))],n_results=min(count,5))
        ids=(rec.get("ids") or [[]])[0]
        docs=(rec.get("documents") or [[]])[0]
        ordered=sorted(zip(ids,docs),key=lambda pair: not bool(restrictions([pair[1]])))
        return {"policy_refs":[i for i,_ in ordered[:3]],"restricted_actions":blocked}
    except Exception:
        ordered=sorted(zip(all_ids,all_docs),key=lambda pair: not bool(restrictions([pair[1]])))
        return {"policy_refs":[i for i,_ in ordered[:3]],"restricted_actions":blocked,"policy_retrieval":"local_fallback"}
