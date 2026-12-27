# Dellivery NDR Rescue

## LIVE APPLICATION — OPERATOR TEST LOGIN

Open **https://13-60-169-22.sslip.io** and paste the following token into the operator login field.

### **OPERATOR ACCESS TOKEN**

### **45b123708f4e2eec464a850e96ae0d190b5455a6fd5c5a8f95900c921ce96772**

Select **Open console**.

> Private reviewer copy: contains an active privileged credential. Do not commit to a public repository or its history.

AI-powered recovery of failed cash-on-delivery (COD) shipments, combining contextual customer chat, brand-specific policies, confirmed TMS updates, an operations console and shipment anomaly screening.

- **Repository:** https://github.com/vaibhavA17V18/dellivery-ndr-rescue
- **Live application:** https://13-60-169-22.sslip.io
- **Competition:** AccioJob India AI Open · Round 2 · December 2026

## Evaluator access / test logins

| Mode | How to enter | What it tests |
|---|---|---|
| Public demo | Open live link → **Try Demo** (no login) | Same React console interface, synthetic cases, scripted chat, sample policy settings, human takeover and simulated write-back. Browser-local only. |
| Live customer evaluation | Open **Live evaluator test (TMS sandbox key)** on the login page; enter an AWB belonging to your authorized sandbox and its API key | Actual backend and AI recovery workflow; confirmed actions may write to that sandbox. Requires evaluation API enabled. |
| Full live operations console | Enter the operator token shown at the top of this private reviewer copy | Actual cases, metrics, brand policies, conversation management, takeover and TMS action audit. |

The public demo does not use Gemini, send messages or modify the external TMS. It is not evidence of live integration. Use the live evaluator route or the authorized operator console to evaluate those features. This private reviewer copy contains the active operator token; do not commit it to the public repository.

### Suggested live walkthrough

1. Open the operations console using the privately supplied evaluator credential, or use the evaluation start form with your own sandbox key and known open NDR AWB.
2. In the operations console select a case and open its customer chat in a separate tab. Request a different address or delivery date in natural language. Review and confirm only correct details.
3. Check the timeline for policy decision, shipment tool call and confirmed write-back. Independently retrieve the shipment from the same TMS sandbox to check the persisted fields.
4. For human takeover, ask to speak to a person; inspect the operator queue, take over and resume AI as appropriate.
5. For brand policies, configure an allowed action or upload a policy-only document; verify that prohibited actions are denied, including at confirmation time.

## Local setup

Prerequisites: Git, Docker with Compose v2, Python 3, Java and Maven (Java version as specified in each service pom.xml). Optional Gemini credentials enable contextual understanding and policy embeddings. Use the competition's hosted TMS sandbox key, not real customer credentials.

```bash
git clone https://github.com/vaibhavA17V18/dellivery-ndr-rescue.git
cd dellivery-ndr-rescue
python3 scripts/setup_env.py
# Edit .env locally; do not commit it.
docker compose config --quiet
docker compose up -d --wait postgres redis
python3 infrastructure/postgres/bootstrap.py
docker compose up -d --build --wait
docker compose ps
```

Open http://localhost:8088 (or PUBLIC_PORT configured in .env). For local operator access, use OPS_TOKEN from your local .env file. Keep existing credentials and database volumes when upgrading; do not run docker compose down -v to fix errors.

### Environment configuration

The tracked [.env.example](.env.example) documents the required parameters; use the setup script to generate private local values.

| Configuration | Purpose |
|---|---|
| POSTGRES_* and service DB passwords | Database access and schema isolation |
| TMS_API_KEY | Authorized hosted TMS sandbox connection |
| INTERNAL_SERVICE_TOKEN, OPS_TOKEN | Service authentication and operator access |
| EVAL_ENABLED | Enable required evaluator API during authorized evaluation |
| GEMINI_API_KEY, CONTEXT_LLM_ENABLED, GEMINI_LLM_MODEL, GEMINI_EMBEDDING_MODEL | Contextual extraction and policy embeddings |
| META_* and CHANNEL_TEST_ALLOWLIST | Optional Meta WhatsApp Cloud API configuration and restricted recipients |
| EXOTEL_* | Optional outbound call provider configuration |
| TMS_POLLING_ENABLED, NDR_PROCESSING_ENABLED, REMINDER_MINUTES, VOICE_MINUTES | Background ingestion and recovery scheduling |

Keep secrets in local .env or deployment secret storage. In Kubernetes use the configured Kubernetes Secret and deployment environment values. No token belongs in the public repository or its history.

## Architecture and stack

React frontend; Kong API Gateway; Java/Spring Boot NDR operations and TMS integration; Python/FastAPI, LangGraph and Gemini for contextual NLU; Chroma for brand-specific policy retrieval; PostgreSQL for durable state; Redis for request limiting; Docker, K3s Kubernetes, AWS EC2, Caddy HTTPS, GitHub Actions and GHCR for deployment.

See [ARCHITECTURE.md](ARCHITECTURE.md) for the service diagram, data model, contracts, safety boundaries and trade-offs.

## Required evaluation endpoints (unchanged)

Enable EVAL_ENABLED=true in the authorized evaluation environment. Start a conversation using a fresh test shipment belonging to your sandbox; avoid real customer records.

```http
POST /api/eval/conversations
Content-Type: application/json

{"awb":"<sandbox awb>","tms_api_key":"<private sandbox key>"}

POST /api/eval/conversations/{id}/messages
Content-Type: application/json

{"text":"Can you bring my parcel tomorrow afternoon?"}
```

The first response includes conversation_id and messages[].text. The message endpoint returns messages[].text. Existing customer chat endpoints and operator routes are retained. Exact TMS action paths: reattempt, address, payment-mode, rto, opt-out; serviceability uses GET /v1/pincodes/{pincode}. See the architecture document for endpoint details. The evaluation key is sent in the request, never stored in the browser demo.

## Feature status and verification

Status is based on recorded development and user-run checks through 27 December 2026; it is not claimed as a new independent test of the final deployed commit.

| Feature | Status / evidence |
|---|---|
| TMS polling, pagination, retries, deduplication | Live hosted sandbox ingestion reported 1,999 NDR records over 40 pages; duplicate prevention checked. The TMS sandbox has rate limits and transient failures. |
| Contextual AI | Live Gemini returned expected structured fields for all three direct contextual tests; fallback timeout tests passed 2/2. Rigid clarification loops were identified and later recovery patches were prepared; final natural-language consistency requires continued validation. |
| Web chat | Live customer chat and confirmed address write-back independently verified against external hosted mock TMS, HTTP 200. |
| Delivery write-back | Confirmed address/reschedule updates independently read back from hosted mock TMS in sandbox tests. This verifies integration, not actual courier delivery or commercial TMS production. |
| Human takeover | Operator takeover/resume implemented and manually tested; customer frustration and unresolved-policy recovery refined in later patches. |
| Brand configuration and RAG | Brand actions, tone and language configuration and policy document ingestion implemented. Policy deny observed in live chat; document-dependent coverage and policy reasoning need broader testing. |
| Shipment anomaly detection | Synthetic Isolation Forest outlier test and scheduled anomaly flagging passed; not a validated fraud or delivery-outcome predictor. |
| WhatsApp | Meta test-number two-way conversation and sandbox TMS reschedule verified; production business number registration and billing not completed. Delivery-specific templates were pending approval at recorded test time. Generic template acceptance is not proof of production delivery. Not enabled for all TMS customer numbers. |
| Outbound messaging | Scheduler produced normal and anomaly template attempt/acceptance events using approved generic test template; custom delivery template delivery remains unverified. |
| Voice | Exotel call request integration available; no verified end-to-end conversational voice experience. |
| Evaluation harness | Implemented for the supplied pilot corpus; no unsupported full-corpus accuracy or cost claim. |
| Deployment | AWS EC2/K3s HTTPS deployment and automated versioned image rollout verified; latest recorded successful commit c6f5a4a. Final submission patch must be published and deployed. |
| Public demo | Browser-local synthetic preview, not a substitute for live integration tests. |

## Tests and reproduction

```bash
mvn -B -f services/tms-integration/pom.xml test
mvn -B -f services/ndr-operations/pom.xml test
(cd frontend && npm install && npm run build)
python3 scripts/verify_all.py
```

Run the Python service tests in its configured environment. The evaluation harness is documented in tests/evaluation; for the authorized supplied data, set EVAL_TMS_API_KEY and OPS_TOKEN privately and run:

```bash
python3 tests/evaluation/run.py --data data/raw/<pack>/sample_conversations.jsonl --limit 300
```

Use the actual measured spend for cost calculations. Do not commit pilot datasets, keys or unredacted customer conversations.

## AI usage log

See [docs/ai-usage-log.md](docs/ai-usage-log.md) for the development assistance and verification record. ChatGPT helped plan architecture, generate and revise code, debug, propose tests and update documentation. The developer selected the approach, integrated the changes, executed deployment and live tests, and is responsible for reviewing and explaining the implementation. Gemini is also the runtime contextual language model; no fine-tuning is claimed.

## Deployment and limitations

The application runs on a single AWS node with Docker images, Kubernetes, Kong routing and Caddy TLS. GitHub Actions builds/tests and publishes versioned images; the EC2 deployment service retrieves releases and rolls out updates. Keep the instance running, monitor disk/health, API quota and certificate renewal, and keep the demo accessible through 31 January as required by the event. Uptime beyond existing checks is not guaranteed. Production next steps: scoped user authentication, monitoring, production WhatsApp registration and template approval, consent-aware outreach, voice validation and stronger failure/scale tests.
