import os
import psycopg
def db():
    return psycopg.connect(host="postgres",port=5432,dbname="dellivery",user="ai_user",password=os.environ["AI_DB_PASSWORD"],connect_timeout=3)
