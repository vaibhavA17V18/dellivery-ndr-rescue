"""Optional real Gemini + Chroma policy smoke. Synthetic policy data only.
Run inside a NEW ai-intelligence image; use an ephemeral Chroma directory, never live index.
"""
import os,tempfile,uuid
from pathlib import Path
if not os.environ.get("GEMINI_API_KEY"):
    raise SystemExit("No Gemini credentials configured; provider test not run")
with tempfile.TemporaryDirectory(prefix="ndr-policy-provider-") as tmp:
    os.environ["CHROMA_PATH"]=tmp
    from app.rag.ingestion.documents import index_policy
    from app.rag.retrieval.search import retrieve
    from app.rag.retrieval.decision import action_decision
    a,b=str(uuid.uuid4()),str(uuid.uuid4())
    index_policy(b"Address changes are not allowed. Delivery reattempts are allowed.", "text/plain", a)
    index_policy(b"Address changes are allowed. Delivery reattempts are allowed.", "text/plain", b)
    assert retrieve("address",a)["policy_refs"]
    assert "address" in retrieve("address",a)["restricted_actions"]
    assert "address" not in retrieve("address",b)["restricted_actions"]
    assert action_decision("address",a)["decision"]=="deny"
    assert action_decision("address",b)["decision"]=="allow"
    print("PASS | Real Gemini embedding, Chroma isolation, action-specific policy decision (synthetic data)")
