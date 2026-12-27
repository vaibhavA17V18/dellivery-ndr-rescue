import time
import psycopg
from fastapi import APIRouter,HTTPException,Header,UploadFile,File,Form
from ..schemas.requests import Ask,Scan
from ..guardrails.privacy import authorize
from ..database.connection import db
from ..config.settings import GEMINI_KEY
from ..agents.workflow import graph
from ..llm.classifier import classify
from ..ml.anomaly import scan
from ..workers.policy_worker import index
from ..observability.telemetry import observe
router=APIRouter()
@router.get("/health")
def health():
    try:
        with db() as conn:conn.execute("SELECT 1")
        return {"status":"UP"}
    except psycopg.Error:raise HTTPException(503,"Database unavailable")
@router.post("/internal/interpret")
def interpret(body:Ask,x_internal_token:str|None=Header(None)):
    authorize(x_internal_token)
    if len(body.text)>2000 or len(body.history)>12:raise HTTPException(400)
    start=time.monotonic()
    result=graph.invoke({"text":body.text,"today":body.today,"language":body.language,"brand_id":body.brand_id,"expected_field":body.expected_field,"model":classify,"draft":body.draft,"history":body.history[-10:],"reason_code":body.reason_code})["result"]
    observe(result,start)
    return result
@router.post("/internal/policies")
async def policies(brand_id:str=Form(...),file:UploadFile=File(...),x_internal_token:str|None=Header(None)):
    authorize(x_internal_token)
    if not GEMINI_KEY:raise HTTPException(503,"Embedding credentials required")
    raw=await file.read(5_000_001)
    if len(raw)>5_000_000:raise HTTPException(413)
    try:return await index(raw,file.content_type,brand_id)
    except HTTPException:raise
    except Exception:raise HTTPException(422,"Policy extraction or indexing failed")
@router.post("/internal/anomalies")
def anomaly(body:Scan,x_internal_token:str|None=Header(None)):
    authorize(x_internal_token)
    return scan(body.rows)

@router.post("/internal/policy-decision")
def policy_decision(body:dict,x_internal_token:str|None=Header(None)):
    authorize(x_internal_token)
    from uuid import UUID
    from ..tools.registry import TOOLS
    try:
        brand=str(UUID(body["brand_id"]))
        return TOOLS["authorize_action"](body["action"],brand,body.get("facts") or {})
    except Exception:raise HTTPException(503,"Policy decision unavailable")

@router.post("/internal/shipment-anomalies")
def shipment_anomalies(body:Scan,x_internal_token:str|None=Header(None)):
    authorize(x_internal_token)
    from ..ml.shipment_anomaly import scan_shipments
    if len(body.rows)>2500:raise HTTPException(400,"Too many shipment snapshots")
    return scan_shipments(body.rows)
