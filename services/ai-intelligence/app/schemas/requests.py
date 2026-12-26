from pydantic import BaseModel, Field
class Ask(BaseModel):
    text:str
    today:str
    language:str="en"
    brand_id:str=""
    expected_field:str=""
    draft:dict=Field(default_factory=dict)
    history:list[dict]=Field(default_factory=list)
    reason_code:str=""
class Scan(BaseModel):
    rows:list[dict]
