# Dellivery NDR Rescue

## Live deployment — 27 December 2026

**Live application:** https://13-60-169-22.sslip.io

Deployed on AWS EC2 using Docker images and K3s Kubernetes,
with Kong API Gateway, Caddy HTTPS, PostgreSQL, Redis and
persistent ChromaDB storage.

### Verified deployment results

- Seven application Pods running successfully.
- Public HTTPS accessibility manually verified.
- 1,999 NDR records ingested from the original hosted TMS
  sandbox across 40 pages.
- Subsequent polling cycles prevented duplicate ingestion.
- Real Gemini contextual extraction and correction verified.
- Customer-approved rescheduling successfully written back
  to the original hosted TMS sandbox.
- External TMS delivery date and time slot independently verified
  for one completed recovery.
- Human takeover manually confirmed by the operator.

### Continuous integration and deployment

GitHub Actions runs Java, Python and frontend checks before
publishing four versioned application images to GHCR.
Automated EC2 release retrieval is pending configuration.

WhatsApp, Exotel voice, full evaluation and remaining recovery
types require separate verification. This is a single-node
pilot deployment, not a high-availability production cluster.

AI-assisted failed-delivery recovery. Java 21/Spring Boot TMS and NDR services, FastAPI/LangGraph agent, PostgreSQL, Redis, Chroma, React, Kong. Polling only for TMS ingestion.

## Existing repository installation (macOS)
Do not overwrite .env, data/, .git/ or database volumes. Use the release installer or the reviewed file list; never blindly overwrite existing migration files. V1/V2 migrations are preserved; new migrations create remaining tables.
```bash
cd ~/Projects/dellivery-ndr-rescue
python3 scripts/setup_env.py
# open .env privately and provide TMS_API_KEY, set EVAL_ENABLED=true for contest tests
docker compose config --quiet
docker compose up -d --wait postgres redis
python3 infrastructure/postgres/bootstrap.py
mvn -B -f services/tms-integration/pom.xml test
mvn -B -f services/ndr-operations/pom.xml test
docker compose up -d --build --wait
docker compose ps
```
If using an already initialized DB, keep existing PostgreSQL password and service passwords; bootstrap resets role passwords to existing .env settings. Never use docker compose down -v to repair an issue.

Open http://localhost:8088 (PUBLIC_PORT). Sign in with the private OPS_TOKEN from .env. On the ops console select a case, open customer chat in a separate tab, then test both operator takeover and agent replies. Do not publish credentials; share a dedicated test operator token with evaluators through their authorized test-login mechanism. No default credential is supplied.

## Exact evaluation API
Enable with EVAL_ENABLED=true and recreate ndr-operations.
```
POST /api/eval/conversations
{"awb":"<sandbox awb>","tms_api_key":"<private sandbox key>"}
POST /api/eval/conversations/{id}/messages
{"text":"Tomorrow morning"}
```
Start and messages return messages[].text; start also returns conversation_id. The agent only confirms writes on positive TMS response. Test using a separate sandbox tenant; avoid real data.

## Other features
- Ops: filters, live metrics, conversation view, timeline, takeover/resume and human replies.
- Chat: templated English, Hindi, Hinglish and Tamil, with contextual Gemini extraction, conversation memory and deterministic validation.
- Meta: set Meta credentials, API version, approved template name/language, verify token/app secret, and consented CHANNEL_TEST_ALLOWLIST. Configure provider callback /api/channels/meta via HTTPS. Operator can send approved template; inbound signed webhook replies only to allowlisted test numbers; no bulk outreach. Verify provider configuration before claiming live support.
- Exotel: configure account, credentials, region host, caller ID, approved flow URL and same test allowlist. Scheduler requests a call for no-reply only once after reminder. This is a configured IVR/call request, not a live AI voice conversation. Provider costs are not guaranteed free.
- Brand policies: configure actions/languages and tone in ops UI. Upload policy-only PDF/image/text with GEMINI_API_KEY; Gemini embedding model and Chroma collection per brand. Retrieved prohibitions can tighten the allowlist. OCR and provider support require testing; avoid personal data.
- Anomaly: exploratory Isolation Forest on brand aggregate NDR volume and attempt number, not validated rescue risk. 
- G1: local eval harness; no sample data check-in. Set EVAL_TMS_API_KEY and OPS_TOKEN privately in shell; run python3 tests/evaluation/run.py --data data/raw/<pack>/sample_conversations.jsonl --limit 300. Use --wait-reminders SECONDS to verify no-reply reminder; use --cost-inr actual measured spend. Tool does not fabricate accuracy or delivered-shipment cost. It reports action-level pilot accuracy, not verified delivery outcome.
- Deployment: Docker Compose is used locally; AWS EC2 with K3s is the verified cloud deployment. Optional Kubernetes generator described in docs/deployment.md. AWS/VM charges, TLS, uptime and provider quotas must be verified by operator.

## Historical development checkpoint
Feature 1 checkpoint 78b8733: user-run polling fetched and processed 2,000 cases; zero duplicates or missing cases, eight JUnit and seven integration checks passed. Those results apply to the checkpoint, not automatically to this release. New full-source changes have local syntax checks and isolated logic tests only; no claim of successful Maven Docker build for this release yet. Real providers, 300-case evaluation, public deployment and full failure tests remain unverified. See docs/discovery.md, ARCHITECTURE.md, docs/ai-usage-log.md, docs/verification.md.

## Safety and secrets
.env excluded; never publish raw data, private reports, credentials or the original ZIP. Rotate credentials included in any previous shared archive before live use (new sandbox tenant keys do not revoke previous credentials automatically). Keep test hooks disabled outside the authorized evaluation. Use HTTPS for public deployment. For production add per-user authentication, scoped authorization, retention, encryption at rest, monitoring, and robust distributed scheduling.

## Modular source layout
AI API, orchestration graph, LLM, privacy, vector policy ingestion/retrieval and anomaly modules reside in separate app packages. Java controllers delegate to service and domain packages. React features have separate modules. See docs/source-index.md and docs/local-check-results.md. Existing Flyway migrations are preserved. The AI service creates an aggregate-only daily interpretation metrics table on first use.

## Current full release

See [release status and limitations](docs/release-status.md). After installation, use `python scripts/verify_all.py` to run the consolidated checks, or `python scripts/verify_all.py --live-seeded` only for the authorized mock sandbox (intentionally updates a selected existing mock shipment).
