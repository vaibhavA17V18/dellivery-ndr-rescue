from typing import TypedDict, Callable
class State(TypedDict,total=False):
    text:str
    today:str
    language:str
    result:dict
    model:Callable[[str],str]
    brand_id:str
    expected_field:str
    draft:dict
    history:list[dict]
    reason_code:str
