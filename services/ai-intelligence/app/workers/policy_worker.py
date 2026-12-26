from starlette.concurrency import run_in_threadpool
from ..rag.ingestion.documents import index_policy
async def index(raw,content_type,brand_id):
    # OCR and network embeddings run outside the async event loop.
    return await run_in_threadpool(index_policy,raw,content_type,brand_id)
