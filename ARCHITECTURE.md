# Architecture
```mermaid
flowchart LR
 External[TMS sandbox] <-->|GET polling and POST stable idempotency key| T[TMS Java]
 T --> R[(Redis per-key window)]
 T --> P[(PostgreSQL tms schema)]
 T -->|internal authenticated outbox| N[NDR Java]
 N --> Q[(PostgreSQL ndr schema)]
 N -->|structured interpretation| A[Python FastAPI / LangGraph]
 A --> C[(Chroma brand collections)]
 A -. optional embeddings and safe intent tokens .-> G[Gemini]
 N -->|allowlisted templates / calls| M[Meta / Exotel]
 U[React operator and customer] --> K[Kong]
 K --> U2[Frontend static files]
 K -->|/api only| N
```
Postgres schemas have independent owners. TMS never accesses NDR tables; it hands off via authenticated POST. AI does not write the TMS. The NDR service chooses deterministic actions; the TMS service owns transport credentials, retry, rate limiting and write audit.

## Data model
tms.connections → events → outbox; polls and requests track transport; writes unique by connection/action/idempotency key. ndr.inbox unique by source event; brands → customers and shipments → addresses and cases → conversations → messages/actions/timeline/operator_control; brand_config linked by brand. Chroma collection names derive from brand UUID; policy refs and restrictive matches returned to planner. Redis is temporary request-rate state with append-only persistence.

## Request contracts
Public via Kong: POST /api/eval/conversations and POST /api/eval/conversations/{id}/messages (EVAL_ENABLED); GET /api/chat/{id}, POST /api/chat/{id}/messages (unguessable conversation ID as capability); /api/ops/* requires X-Ops-Token; /api/channels/meta requires provider verification/signature. Internal TMS and AI routes are not exposed through Kong. No TMS webhook ingestion: polling only. Meta webhook is separate and receives customer messages, not NDR events.

## Transaction choices
Page and outbox insertion plus progress are atomic. NDR inbox receipt idempotent and cases unique per connection and NDR ID. A TMS write is logged before sending and repeats stable key for transport retries; NDR logs intent/outcome and does not say success on ambiguous response. Unknown non-opt-out changes wait for review if different proposed payload. Local customer opt-out is immediate; external opt-out unknowns are retried without contacting customer. A pause flag can block subsequent AI actions; a TMS request already sent cannot be undone.

## Trade-offs and limitations
Single TMS polling replica for pilot; scaling pollers needs distributed coordination. Redis limits local app calls only; external harness traffic can consume API quota; provider cooldown across replicas is not fully coordinated. Chat capability links are sensitive; production needs per-user identity, short-lived access tokens, audit retention, encryption and TLS. Raw internal chat and customer rows remain restricted; redact exported data. Optional AI uses a narrow safe-token projection for generation; deterministic NLU and templates handle actual actions. RAG supplies references and restrictive policy matches; it is not unrestricted document question answering. No trained rescue prediction, anomaly scan is exploratory. Actual delivery outcomes and payment settlement need status reconciliation. Provider sends are acceptance only, not delivery proof. Human takeover cannot cancel an in-flight external write. Kubernetes manifest generator is a single-node pilot deployment, not HA. 
