import os
INTERNAL_TOKEN=os.getenv("INTERNAL_SERVICE_TOKEN","")
GEMINI_KEY=os.getenv("GEMINI_API_KEY","")
LLM_MODEL=os.getenv("GEMINI_LLM_MODEL","gemini-3.5-flash-lite")
EMBEDDING_MODEL=os.getenv("GEMINI_EMBEDDING_MODEL","gemini-embedding-001")
CHROMA_PATH=os.getenv("CHROMA_PATH","/chroma")
