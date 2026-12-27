"""Generate a private single-node Kubernetes deployment; no credentials committed."""
import json, os, re, sys
from pathlib import Path
root=Path(__file__).resolve().parents[2]
out=root/"infrastructure/kubernetes/generated"
out.mkdir(parents=True,exist_ok=True);out.chmod(0o700)
os.umask(0o077)
env=dict(line.split("=",1) for line in Path(os.environ.get("DEPLOY_ENV_FILE",str(root/".env"))).read_text().splitlines() if "=" in line and not line.lstrip().startswith("#"))
for key in ("POSTGRES_PASSWORD","TMS_DB_PASSWORD","NDR_DB_PASSWORD","AI_DB_PASSWORD","TMS_API_KEY","OPS_TOKEN","INTERNAL_SERVICE_TOKEN"):
    if not env.get(key) or env[key]=="replace_me":raise SystemExit("Missing "+key)
for key in ("TMS_DB_PASSWORD","NDR_DB_PASSWORD","AI_DB_PASSWORD"):
    if not re.fullmatch("[a-f0-9]{64}",env[key]):raise SystemExit("Expected generated hex password: "+key)
ns="dellivery"
def resource(api,kind,name,**fields):return {"apiVersion":api,"kind":kind,"metadata":{"name":name,"namespace":ns},**fields}
def write(name,items):
    p=out/name;p.write_text(json.dumps({"apiVersion":"v1","kind":"List","items":items},indent=2));p.chmod(0o600)
def service(name,port,target=None,nodeport=None):
    p={"port":port,"targetPort":target or port}
    if nodeport:p["nodePort"]=nodeport
    return resource("v1","Service",name,spec={"selector":{"app":name},"ports":[p],"type":"NodePort" if nodeport else "ClusterIP"})
def pvc(name,size):return resource("v1","PersistentVolumeClaim",name,spec={"accessModes":["ReadWriteOnce"],"resources":{"requests":{"storage":size}}})
def deploy(name,image,port,extra=None,volume=None,probe=None,secret_keys=None,command=None,mount_config=None):
    container={"name":name,"image":image,"imagePullPolicy":"IfNotPresent","ports":[{"containerPort":port}]}
    extra=dict(extra or {})
    memory={
        "postgres":("96Mi","320Mi"),
        "redis":("32Mi","128Mi"),
        "tms-integration":("256Mi","640Mi"),
        "ndr-operations":("256Mi","640Mi"),
        "ai-intelligence":("192Mi","1Gi"),
        "frontend":("16Mi","96Mi"),
        "kong":("96Mi","384Mi")
    }
    request,limit=memory[name]
    container["resources"]={
        "requests":{"cpu":"50m","memory":request},
        "limits":{"memory":limit}
    }
    if name in ("tms-integration","ndr-operations"):
        extra["JAVA_TOOL_OPTIONS"]="-Xms64m -Xmx256m -XX:ActiveProcessorCount=2 -XX:+UseSerialGC"
        extra["SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE"]="5"
    if name=="kong":
        extra["KONG_NGINX_WORKER_PROCESSES"]="1"
    if name=="ai-intelligence":
        extra.update({"OMP_NUM_THREADS":"1","OPENBLAS_NUM_THREADS":"1"})
    if secret_keys:container["env"]=[{"name":k,"valueFrom":{"secretKeyRef":{"name":"rescue-secrets","key":k,"optional":False}}} for k in secret_keys]
    container.setdefault("env",[]).extend([{"name":k,"value":v} for k,v in (extra or {}).items()])
    vols=[];mounts=[]
    if volume:
        vol,path=volume;vols.append({"name":"data","persistentVolumeClaim":{"claimName":vol}});mounts.append({"name":"data","mountPath":path})
    if mount_config:
        vols.append({"name":"config","configMap":{"name":mount_config[0]}});mounts.append({"name":"config","mountPath":mount_config[1],"readOnly":True})
    if mounts:container["volumeMounts"]=mounts
    if command:container["args"]=command
    if probe:container["readinessProbe"]={"httpGet":{"path":probe,"port":port},"initialDelaySeconds":5,"periodSeconds":10}
    return resource("apps/v1","Deployment",name,spec={"replicas":1,"strategy":{"type":"Recreate"} if volume else {"type":"RollingUpdate"},"selector":{"matchLabels":{"app":name}},"template":{"metadata":{"labels":{"app":name}},"spec":{"containers":[container],"volumes":vols}}})
namespace={"apiVersion":"v1","kind":"Namespace","metadata":{"name":ns}}
env.setdefault("POSTGRES_DB","dellivery");env.setdefault("POSTGRES_USER","postgres")
secret=resource("v1","Secret","rescue-secrets",type="Opaque",stringData={k:env.get(k,"") for k in ("POSTGRES_PASSWORD","TMS_DB_PASSWORD","NDR_DB_PASSWORD","AI_DB_PASSWORD","TMS_API_KEY","OPS_TOKEN","INTERNAL_SERVICE_TOKEN","GEMINI_API_KEY","META_TOKEN","META_APP_SECRET","META_VERIFY_TOKEN","EXOTEL_KEY","EXOTEL_TOKEN")})
storage=[namespace,secret,pvc("postgres-data","8Gi"),pvc("redis-data","1Gi"),pvc("chroma-data","3Gi"),
    service("postgres",5432),service("redis",6379),
    deploy("postgres","postgres:17",5432,{"POSTGRES_DB":"dellivery","POSTGRES_USER":"postgres","POSTGRES_INITDB_ARGS":"--auth-local=scram-sha-256 --auth-host=scram-sha-256","POSTGRES_HOST_AUTH_METHOD":"scram-sha-256"},("postgres-data","/var/lib/postgresql/data"),secret_keys=["POSTGRES_PASSWORD"]),
    deploy("redis","redis:7-alpine",6379,volume=("redis-data","/data"),command=["redis-server","--appendonly","yes"])]
# Redis image ENTRYPOINT already accepts redis-server; args explicitly select it.
write("00-storage.json",storage)
sql=["BEGIN;","REVOKE ALL ON DATABASE dellivery FROM PUBLIC;","REVOKE ALL ON SCHEMA public FROM PUBLIC;"]
for stage in ("tms","ndr","ai"):
    user=stage+"_user";pw=env[stage.upper()+"_DB_PASSWORD"]
    sql += [f"DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='{user}') THEN CREATE ROLE {user} LOGIN; END IF; END $$;",
            f"ALTER ROLE {user} PASSWORD '{pw}';",f"GRANT CONNECT ON DATABASE dellivery TO {user};",f"CREATE SCHEMA IF NOT EXISTS {stage} AUTHORIZATION {user};",
            f"ALTER ROLE {user} IN DATABASE dellivery SET search_path TO {stage};"]
sql.append("COMMIT;")
bootstrap_secret=resource("v1","Secret","bootstrap-sql",type="Opaque",stringData={"bootstrap.sql":"\n".join(sql)})
job=resource("batch/v1","Job","db-bootstrap",spec={"backoffLimit":3,"template":{"spec":{"restartPolicy":"OnFailure","containers":[{"name":"bootstrap","image":"postgres:17","command":["sh","-c","until pg_isready -h postgres -U postgres -d dellivery; do sleep 2; done; psql -h postgres -U postgres -d dellivery -v ON_ERROR_STOP=1 -f /sql/bootstrap.sql"],"env":[{"name":"PGPASSWORD","valueFrom":{"secretKeyRef":{"name":"rescue-secrets","key":"POSTGRES_PASSWORD"}}}],"volumeMounts":[{"name":"sql","mountPath":"/sql","readOnly":True}]}],"volumes":[{"name":"sql","secret":{"secretName":"bootstrap-sql"}}]}}})
write("01-bootstrap.json",[bootstrap_secret,job])
image_keys={"tms-integration":"TMS_IMAGE","ndr-operations":"NDR_IMAGE","ai-intelligence":"AI_IMAGE","frontend":"FRONTEND_IMAGE"}
images={n:os.environ.get(k,"") for n,k in image_keys.items()}
if not all(images.values()):raise SystemExit("Set TMS_IMAGE NDR_IMAGE AI_IMAGE FRONTEND_IMAGE to accessible immutable image references; storage manifests created.")
def vals(keys):return {k:env.get(k) or {"META_TEMPLATE_LANGUAGE":"en_US","META_ANOMALY_TEMPLATE_LANGUAGE":"en_US","EXOTEL_HOST":"api.exotel.com"}.get(k,"") for k in keys}
apps=[service("tms-integration",8080),service("ndr-operations",8080),service("ai-intelligence",8000),service("frontend",80),service("kong",8000,nodeport=30080),
 deploy("tms-integration",images["tms-integration"],8080,{"TMS_API_BASE_URL":env.get("TMS_API_BASE_URL","https://d2fx6o52qv8n2b.cloudfront.net"),"TMS_POLLING_ENABLED":"true","TMS_OUTBOX_ENABLED":"true"},probe="/actuator/health",secret_keys=["TMS_DB_PASSWORD","TMS_API_KEY","INTERNAL_SERVICE_TOKEN"]),
 deploy("ndr-operations",images["ndr-operations"],8080,{"NDR_PROCESSING_ENABLED":"true","EVAL_ENABLED":env.get("EVAL_ENABLED","false"),"ANOMALY_AUTO_ENABLED":env.get("ANOMALY_AUTO_ENABLED","true"),**vals(["META_PHONE_ID","META_API_VERSION","META_TEMPLATE_NAME","META_TEMPLATE_LANGUAGE","META_ANOMALY_TEMPLATE_NAME","META_ANOMALY_TEMPLATE_LANGUAGE","CHANNEL_TEST_ALLOWLIST","EXOTEL_ACCOUNT","EXOTEL_HOST","EXOTEL_CALLER","EXOTEL_FLOW_URL"])},probe="/actuator/health",secret_keys=["NDR_DB_PASSWORD","INTERNAL_SERVICE_TOKEN","OPS_TOKEN","META_TOKEN","META_VERIFY_TOKEN","META_APP_SECRET","EXOTEL_KEY","EXOTEL_TOKEN"]),
 deploy("ai-intelligence",images["ai-intelligence"],8000,{"CHROMA_PATH":"/chroma","CONTEXT_LLM_ENABLED":env.get("CONTEXT_LLM_ENABLED","false"),"GEMINI_LLM_MODEL":env.get("GEMINI_LLM_MODEL","gemini-3.5-flash-lite"),"GEMINI_EMBEDDING_MODEL":env.get("GEMINI_EMBEDDING_MODEL","gemini-embedding-001")},("chroma-data","/chroma"),"/health",["AI_DB_PASSWORD","INTERNAL_SERVICE_TOKEN","GEMINI_API_KEY"]),
 deploy("frontend",images["frontend"],80,probe="/"),
 resource("v1","ConfigMap","kong-config",data={"kong.yaml":(root/"infrastructure/kong/kong.yaml").read_text()}),
 deploy("kong","kong:3.9",8000,{"KONG_DATABASE":"off","KONG_DECLARATIVE_CONFIG":"/kong/kong.yaml","KONG_ADMIN_LISTEN":"off","KONG_PROXY_ACCESS_LOG":"/dev/null"},mount_config=("kong-config","/kong"))]
write("02-apps.json",apps)
print("Generated private manifests in infrastructure/kubernetes/generated (ignored by Git).")
