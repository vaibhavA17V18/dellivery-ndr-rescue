# Dellivery NDR Rescue — Architecture

## 1. Service diagram

```mermaid
flowchart LR
  C[Customer web chat] --> HTTPS[Caddy HTTPS]
  O[Operator / evaluator] --> HTTPS
  HTTPS --> K[Kong API Gateway]
  K --> F[React frontend / Nginx]
  K --> N[NDR Operations - Java Spring Boot]
  TMS[Competition hosted TMS sandbox] <-->|Poll NDR / validated action calls| T[TMS Integration - Java Spring Boot]
  T --> R[(Redis rate limit)]
  T --> TP[(PostgreSQL tms schema)]
  T -->|Authenticated outbox delivery| N
  N --> NP[(PostgreSQL ndr schema)]
  N <-->|Contextual interpretation / policy / anomaly| A[AI Intelligence - FastAPI and LangGraph]
  A --> G[Gemini contextual model and embeddings]
  A --> V[(Chroma brand collections)]
  A --> ML[Isolation Forest and deterministic anomaly rules]
  N -->|Allowlisted test messages| WA[Meta WhatsApp Cloud API]
  WA -->|Signed customer webhook| HTTPS
  N -->|Configured call request| EX[Exotel]
  N -->|Validated typed action| T
  F -.-> D[Isolated browser demo - synthetic fixtures]
```

The public demo is a UI-only simulation with browser-local state; it does not access private operator routes, Gemini, provider APIs or external TMS data. Live evaluator chat uses the same NDR service as the existing web chat and requires a valid sandbox key. Meta production onboarding is incomplete.

## 2. Data model

```mermaid
erDiagram
  TMS_CONNECTION ||--o{ TMS_EVENT : ingests
  TMS_CONNECTION ||--o{ TMS_WRITE : authorizes
  TMS_EVENT ||--o{ TMS_OUTBOX : publishes
  BRAND ||--o{ SHIPMENT : owns
  BRAND ||--o| BRAND_CONFIG : configures
  CUSTOMER ||--o{ SHIPMENT : receives
  SHIPMENT ||--o{ CASE : generates
  SHIPMENT ||--o{ ADDRESS : records
  CASE ||--o{ CONVERSATION : tracks
  CONVERSATION ||--o{ MESSAGE : contains
  CONVERSATION ||--o{ ACTION : proposes
  CASE ||--o{ TIMELINE : audits
  CONVERSATION ||--o{ OPERATOR_CONTROL : records
```

Logical relationships; physical columns, constraints and cardinalities are defined in service Flyway migrations.

| Storage | Responsibility |
|---|---|
| PostgreSQL tms schema | Connections, polling, events, outbox, transport/request and write audit |
| PostgreSQL ndr schema | Inbox deduplication, brands, customers, shipments, cases, addresses, conversations, messages, actions, timeline, operator control and brand configuration |
| Redis | Per-key API rate-window state; not authoritative business state |
| Chroma | Brand-separated policy chunks and embeddings; policy references returned to the decision workflow |
| Browser demo | Synthetic sample cases, local chat simulation and sample settings, scoped to a randomly generated browser demo session |

Database schemas have separate owners. TMS ingestion sends events through authenticated interfaces, not direct writes into NDR tables. The NDR service owns conversation decisions; only TMS integration owns external transport and credentials.

## 3. Recovery workflow

```mermaid
sequenceDiagram
  participant T as TMS sandbox
  participant I as TMS integration
  participant N as NDR operations
  participant A as AI intelligence
  participant U as Customer
  I->>T: Poll open NDR pages
  I->>N: Deliver deduplicated event
  N->>A: Screen shipment / interpret conversation
  N->>U: Start or continue chat
  U->>N: Natural-language request
  N->>A: Message + conversation context + draft
  A-->>N: Structured intent / fields / policy signals
  N->>N: Validate policy, dates, serviceability and state
  N-->>U: Clarification or proposed resolution
  U->>N: Confirm the current proposal
  N->>I: Typed approved action + idempotency key
  I->>T: Send address / reattempt / other permitted action
  T-->>I: Result
  I-->>N: Confirmed / rejected / uncertain result
  N-->>U: Truthful result or human review
```

Context is preserved across turns; incomplete information is clarified, and allowed alternatives should be offered when a policy denies the request. A contextual model interprets text; deterministic state, confirmation and brand policy enforce writes. Human takeover pauses AI actions. Uncertain results remain open for review rather than making false promises.

## 4. API and tool contracts (preserved)

| Interface | Contract |
|---|---|
| Evaluation start | POST /api/eval/conversations with awb and tms_api_key |
| Evaluation message | POST /api/eval/conversations/{id}/messages with text |
| Customer chat | GET /api/chat/{id}; POST /api/chat/{id}/messages |
| Operator | /api/ops/*, authenticated by X-Ops-Token |
| Meta | GET /api/channels/meta verification; POST /api/channels/meta signed inbound payload |
| External TMS read | GET /v1/ndr, GET /v1/shipments/{awb}, GET /v1/pincodes/{pincode} |
| External TMS mutations | POST /v1/shipments/{awb}/reattempt, /address, /payment-mode, /rto, /opt-out |

Existing typed action identifiers are address, reattempt, payment-mode, rto and opt-out. The agent is not granted arbitrary SQL, generic HTTP or unchecked mutation capabilities. The supplied evaluator contracts are unchanged by the submission frontend patch. Internal TMS/AI routes are not exposed through Kong. TMS ingestion is polling only; the Meta webhook is a separate customer messaging channel.

## 5. Reliability and safety

- Paginate polling, deduplicate source events, apply per-key request limiting, and handle transient failures with retries/cooldown.
- Log approved write intent before transport; preserve stable idempotency keys for retries. Reconcile unknown outcomes before claiming success or repeating changes.
- Validate structured input, dates, address and serviceability; check brand action settings and retrieved restrictions before mutation. Customer confirmation must match the current proposal.
- Respect opt-out; pause AI for operator takeover and escalate when remaining permitted options cannot safely resolve the case. Do not promise refunds, actual delivery or payment completion without evidence.
- Use HTTPS, internal service authentication, scoped brand retrieval and provider webhook signature verification. Operator access token stays private; chat links are capability URLs and should not be shared publicly.
- Never enable unrestricted real-customer messaging just to facilitate a demo. Production consent and provider setup are required.

## 6. Trade-offs

| Decision | Benefit | Limitation / follow-up |
|---|---|---|
| Java and Python monorepo of microservices | Independent service boundaries and deployment; Python ML/LLM ecosystem | More networking and operational complexity than one modular monolith |
| Pretrained Gemini + LangGraph + deterministic policy tools | Contextual natural language without training infrastructure; constrained writes | Provider latency, outages and inconsistent interpretation; fallback and regression tests necessary |
| Chroma per-brand retrieval + structured policy gates | Brand isolation and explicit restrictions | Documents can be ambiguous; indexing/retrieval failure must not silently authorize writes |
| PostgreSQL + Redis | Durable audit/state and separate transient rate limiting | Requires backups and coordination across replicas; external API traffic also consumes quota |
| Polling + outbox | Matches supplied TMS API, recoverable delivery between services | Poll interval and pagination can increase latency; distributed scheduling needs further work |
| Isolation Forest + explicit anomaly rules | Flags unusual patterns for review without labels | Synthetic screening tests do not establish production precision/recall; never auto-cancel based only on a score |
| Single-node K3s on AWS with CI/CD | Affordable live pilot with versioned rollouts | No high availability; monitoring, storage, DNS/TLS and availability need ongoing care |
| Protected operator console + public browser demo | Evaluators can explore without leaking privileged credentials | Demo is not backend proof; live evaluation requires an authorized sandbox key/private operator credential |
| Meta test sender and allowlist | Real two-way transport can be tested safely | Production onboarding and approved delivery templates needed before broad outreach; voice remains unverified |

## 7. Verification and next steps

See README feature status, docs/verification.md and docs/ai-usage-log.md. Live user-run evidence includes hosted mock TMS read-back from web and WhatsApp sandbox cases, contextual Gemini tests and successful Kubernetes rollouts. Final deployment, public access, secret history and evaluator API availability must be checked on the actual final commit. Expand natural-conversation regression coverage, enable scoped reviewer access, complete WhatsApp production setup and monitor inference cost and actual delivery outcomes.
