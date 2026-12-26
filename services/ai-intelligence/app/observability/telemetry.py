import logging,time
from ..database.metrics import record
logger=logging.getLogger("dellivery.ai")
def observe(result,start):
    elapsed=int((time.monotonic()-start)*1000)
    try:record(result.get("intent","unknown"),elapsed,result.get("policy_unavailable",False))
    except Exception:logger.warning("AI aggregate metrics unavailable")
    logger.info("AI interpretation completed in %d ms",elapsed)
