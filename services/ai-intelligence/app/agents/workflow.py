from langgraph.graph import StateGraph,START,END
from ..context.state import State
from ..tools.registry import TOOLS
from .turn import llm_node

def parse_node(state):
    return {"result":TOOLS["interpret_message"](state["text"],state["today"],state.get("language","en"))}
def policy_node(state):
    result=state["result"]
    if state.get("brand_id") and result["intent"] in {"address","schedule","prepaid","refuse","confirm","combined"}:
        try:
            result={**result,**TOOLS["lookup_policy"](result["intent"],state["brand_id"])}
        except Exception:
            result={**result,"policy_refs":[],"policy_unavailable":True}
    return {"result":result}
g=StateGraph(State)
g.add_node("parse",parse_node)
g.add_node("classify",llm_node)
g.add_node("policy",policy_node)
g.add_edge(START,"parse")
g.add_edge("parse","classify")
g.add_edge("classify","policy")
g.add_edge("policy",END)
graph=g.compile()
