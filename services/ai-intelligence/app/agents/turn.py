"""Context-aware NLU. Local raw text stays local; cloud receives allowlisted tokens only."""
from ..guardrails.privacy import safe_intent_tokens
from ..llm.semantic import classify_local
from ..context.language import explicit_language,select
from ..guardrails.field_input import valid_address_value, conversation_only, expected_value, natural_address, needs_human, followup

def fallback_node(state):
    result=dict(state["result"])
    text=state["text"]
    previous=state.get("language","en")
    expected=state.get("expected_field","")
    explicit=explicit_language(text)
    if explicit:return {"result":{"intent":"language_choice","language":explicit}}
    kind=result["intent"]
    # Context-specific fallback for explicit destination choices only. Never authorize a write.
    if (state.get("draft") or {}).get("address_choice") and kind not in {"stop","refund","abuse","deny","confirm"} and not needs_human(text):
        import re
        choice=text.casefold().strip().rstrip(".!?").replace("’","'")
        new=re.fullmatch(r"(?:yes[, ]+)?(?:that's (?:my|the) new (?:address|home|place)|that is (?:my|the) new (?:address|home|place)|that's where i live now|i(?:'ve| have) moved there|i moved there|use (?:that location|the new address|my new address)(?: instead)?|correct my address)",choice)
        old=re.fullmatch(r"(?:no[, ]+)?(?:bring it where you normally do|leave the destination as it was|(?:the|my) original (?:delivery )?address is fine|(?:keep|use) (?:my|the) (?:same|old|existing|original|current) address|reschedule only|no address change)",choice)
        if new or old:
            return {"result":{"intent":"address" if new else "schedule","explicit_address_change" if new else "existing_address_only":True,"language":select(text,result["language"],previous)}}
    # Resolve valid short field answers before semantic intent matching.
    candidate=expected_value(expected,text) if expected in {"line1","landmark","city","pincode"} else None
    natural=natural_address(text) if kind in {"unknown","address"} else {}
    if natural:
        result.update(natural);result["intent"]="address"
    for field in ("line1","landmark","city","pincode"):
        if field in result and not valid_address_value(field,result[field]):
            result.pop(field);result["invalid_field"]=field
    kind=result["intent"]
    fields=any(f in result for f in ("line1","landmark","city","pincode"))
    if kind=="combined":
        if needs_human(text):return {"result":{"intent":"help","language":select(text,result["language"],previous)}}
        candidate=result.get("address_candidate","")
        if candidate and not valid_address_value("line1",candidate):result.pop("address_candidate",None)
        result["language"]=select(text,result["language"],previous)
        return {"result":result}
    if kind in {"stop","refund","abuse","deny","clarify","confirm"}:
        result["language"]=select(text,result["language"],previous)
        return {"result":result}
    if needs_human(text):
        return {"result":{**result,"intent":"help","language":select(text,result["language"],previous)}}
    if followup(text) and not fields:
        return {"result":{**result,"intent":"followup","language":select(text,result["language"],previous)}}
    if kind=="help" and not fields:
        # A generic mention of support is not consent to hand over.
        return {"result":{**result,"intent":"followup","language":select(text,result["language"],previous)}}
    if expected in {"line1","landmark","city","pincode"} and kind in {"unknown","address"} and not fields and candidate:
        result.update({"intent":"address",expected:candidate,"inferred_address":True})
        fields=True
    if fields and result["intent"] in {"unknown","address"}:
        result["intent"]="address"
        result["language"]=select(text,result["language"],previous,neutral=True)
        return {"result":result}
    if expected in {"slot","date"} and kind=="unknown" and ("slot" in result or "date" in result):
        result["intent"]="schedule"
    semantic=classify_local(text) if result["intent"] in {"unknown","offtopic"} or (len(text.split())>=3 and result["language"]=="en") else {}
    result["language"]=select(text,result["language"],previous,semantic.get("language"))
    label=semantic.get("intent")
    if result["intent"]=="unknown":
        if label in {"schedule","address","prepaid","refuse"}:result.update(intent=label,semantic_only=True)
        elif label in {"stop","refund","offtopic","deny"}:result["intent"]=label
        elif label=="help":result["intent"]="followup"  # model similarity alone cannot transfer ownership
    if expected in {"line1","landmark","city","pincode"} and result["intent"] in {"unknown","address"}:
        result["intent"]="field_invalid"
    if result["intent"]=="unknown" and conversation_only(text):result["intent"]="followup"
    safe=safe_intent_tokens(text)
    if result["intent"]=="unknown" and safe and state.get("model"):
        label=state["model"](safe)
        if label in {"offtopic","refund"}:result["intent"]=label
        elif label=="help":result["intent"]="followup"
    return {"result":result}

from .local_parser import local_parse
from ..llm.contextual import interpret as contextual_interpret, enabled as contextual_enabled

def llm_node(state):
    text=state["text"]
    local=state["result"]
    from ..guardrails.injection import suspected
    if suspected(text):
        return {"result":{"intent":"security_redirect","language":state.get("language","en"),"nlu_source":"guardrail"}}
    explicit=explicit_language(text)
    if explicit or local["intent"] in {"stop","confirm","deny"} or needs_human(text):
        return fallback_node(state)
    # Unsupported changes must never become an accidental cancellation.
    import re
    if re.search(r"(?iu)\b(?:quantity|wrong item|extra items|duplicate order|too many orders|reduce (?:my )?order|only (?:one|two|[1-9]) (?:item|order|piece)|ordered (?:one|1|two|2).{0,50}(?:five|5|extra))\b|(?:ek|एक).{0,20}(?:paanch|पांच|पाँच|5).{0,15}(?:order|ऑर्डर)",text):
        return {"result":{"intent":"quantity_issue","language":select(text,local["language"],state.get("language","en")),"nlu_source":"local_safety"}}
    if contextual_enabled():
        try:
            value=contextual_interpret(state)
            if value is not None:return {"result":value}
        except Exception:
            result=fallback_node(state)["result"]
            return {"result":{**result,"nlu_source":"local_model_unavailable"}}
    return {"result":{**fallback_node(state)["result"],"nlu_source":"local"}}
