import os

import psycopg
from fastapi import FastAPI, HTTPException

app = FastAPI(title="AI Intelligence Service")


@app.get("/health")
def health():
    try:
        with psycopg.connect(
            host="postgres",
            port=5432,
            dbname="dellivery",
            user="ai_user",
            password=os.environ["AI_DB_PASSWORD"],
            connect_timeout=3,
        ) as conn:
            conn.execute("SELECT 1")

        return {"status": "UP"}

    except psycopg.Error:
        raise HTTPException(
            status_code=503,
            detail="Database unavailable",
        )
