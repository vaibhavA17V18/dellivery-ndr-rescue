# Deployment
## Docker Compose first
Use the root README steps. Do not expose PostgreSQL, Redis, AI or internal APIs directly. Kong exposes one public port. For public testing terminate TLS at an approved reverse proxy/load balancer and restrict access for the evaluation duration. Set EVAL_ENABLED=true only during the authorized contest. Provide a separate test token; no production secrets. AWS costs and quotas depend on the actual account: no free-hosting promise.

## Optional Kubernetes / k3s single-node path
Use an approved cluster with dynamic persistent volumes and sufficient memory. Build/push four images to an accessible registry (TMS Java, NDR Java, AI Python, React). Pass immutable image references in four shell environment variables TMS_IMAGE, NDR_IMAGE, AI_IMAGE, FRONTEND_IMAGE; use private image pull secrets if needed. Run:
```bash
python3 infrastructure/kubernetes/generate.py
kubectl apply -f infrastructure/kubernetes/generated/00-storage.json
kubectl apply -f infrastructure/kubernetes/generated/01-bootstrap.json
kubectl -n dellivery wait --for=condition=complete job/db-bootstrap --timeout=180s
kubectl apply -f infrastructure/kubernetes/generated/02-apps.json
kubectl -n dellivery get pods,svc,pvc
```
Manifests contain secrets; never publish generated directory. Kubernetes Secrets are not encrypted by default in all clusters. NodePort 30080 is for pilot smoke tests; do not expose raw HTTP to the internet. Configure actual TLS, firewall, backups, access policies, secure registry, and confirmed persistent storage. This is untested deployment scaffolding, not a claim of a functioning AWS link or production HA. Kubernetes is optional for local functionality; do not lose the contest deadline to a cluster setup failure.
