"""Explicit read-only, typed AI tools. All shipment writes remain Java-authorized."""
from datetime import date
from ..agents.local_parser import local_parse

def interpret_message(text,today,language):
    return local_parse(text,date.fromisoformat(today),language)

def lookup_policy(intent,brand_id):
    from ..rag.retrieval.search import retrieve
    return retrieve(intent,brand_id)

TOOLS = {"interpret_message": interpret_message, "lookup_policy": lookup_policy}

def authorize_action(action,brand_id,facts=None):
    from ..rag.retrieval.decision import action_decision
    return action_decision(action,brand_id,facts)

TOOLS["authorize_action"]=authorize_action
