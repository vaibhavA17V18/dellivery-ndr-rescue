from pathlib import Path
import secrets,os
p=Path(".env")
current=p.read_text() if p.exists() else ""
keys={line.split("=",1)[0] for line in current.splitlines() if "=" in line and not line.startswith("#")}
defaults={"POSTGRES_DB":"dellivery","POSTGRES_USER":"postgres","POSTGRES_PASSWORD":secrets.token_hex(32),"TMS_DB_PASSWORD":secrets.token_hex(32),"NDR_DB_PASSWORD":secrets.token_hex(32),"AI_DB_PASSWORD":secrets.token_hex(32),"INTERNAL_SERVICE_TOKEN":secrets.token_hex(32),"OPS_TOKEN":secrets.token_hex(32),"TMS_API_KEY":"","EVAL_ENABLED":"false"}
os.umask(0o077)
with p.open("a") as f:
    if current and not current.endswith("\n"):f.write("\n")
    for k,v in defaults.items():
        if k not in keys:f.write(f"{k}={v}\n")
p.chmod(0o600)
print("Local .env prepared; enter TMS_API_KEY privately if empty. Set EVAL_ENABLED=true only for competition.")
