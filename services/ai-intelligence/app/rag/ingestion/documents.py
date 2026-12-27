import hashlib,io
from fastapi import HTTPException
from ...guardrails.privacy import validate_policy_text
from ..chunking.chunker import chunks
from ..embeddings.gemini_embeddings import embedding
from ..retrieval.store import collection

def extract(raw,content_type):
    if content_type=="application/pdf":
        from pypdf import PdfReader
        reader=PdfReader(io.BytesIO(raw))
        if len(reader.pages)>50:raise ValueError("Too many pages")
        pages=[]
        for page in reader.pages:
            text=page.extract_text() or ""
            images=list(page.images)
            if len(images)>8:raise ValueError("Too many embedded images on policy page")
            parts=[text]
            for image in images:
                img=image.image
                if img.width*img.height>15_000_000:raise ValueError("Image too large")
                # Read substantial images as well as digital text (mixed policies).
                if not text.strip() or (img.width>=200 and img.height>=200):
                    import pytesseract
                    parts.append(pytesseract.image_to_string(img,lang="eng+hin+tam",timeout=15))
            text="\n".join(parts)
            if not text.strip():raise ValueError("Unreadable policy page")
            pages.append(text)
        return "\n".join(pages)
    if content_type in ("image/png","image/jpeg","image/webp"):
        from PIL import Image
        import pytesseract
        img=Image.open(io.BytesIO(raw))
        if img.width*img.height>15_000_000:raise ValueError("Image too large")
        return pytesseract.image_to_string(img,lang="eng+hin+tam",timeout=15)
    if content_type=="text/plain":return raw.decode("utf-8")
    raise HTTPException(415)

def index_policy(raw,content_type,brand_id):
    text=extract(raw,content_type)
    validate_policy_text(text)
    from ...guardrails.injection import suspected
    if suspected(text):raise HTTPException(422,"Document contains unsafe instructions")
    if len(text)>40000:raise HTTPException(422,"Policy too long; split into smaller documents")
    parts=chunks(text)
    if not parts:raise HTTPException(400,"No readable policy text")
    ids=[hashlib.sha256(c.encode()).hexdigest() for c in parts]
    col=collection(brand_id)
    existing=set(col.get(ids=ids,include=[]).get("ids") or [])
    new=[(i,c) for i,c in zip(ids,parts) if i not in existing]
    if new:col.upsert(ids=[i for i,c in new],documents=[c for i,c in new],embeddings=[embedding(c) for i,c in new])
    return {"indexed":len(parts),"new_chunks":len(new),"policy_refs":ids,"chunk_count":col.count()}
