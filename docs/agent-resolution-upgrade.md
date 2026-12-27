# Agent resolution upgrade

Baseline: deployed commit `e9a192db94f0826a77ab29e4775330f0bbbca5cc`.
The ZIP installer applies only changed source files. No .env, keys, live TMS connection, existing DB
volumes or old migration files are replaced. CI receives an isolated integration gate. V4 is an additive Flyway migration
that records whether a brand's newly uploaded policy index is present. The installer accepts a clean exact baseline or the complete exact previous ZIP state. Unrelated local edits are rejected. If the prior release differs, the installer stops rather than guessing.

## Walkthrough
1. Open an existing recovery case. Click Take over. AI remains paused; human text is stored.
2. In Resolve this NDR choose address, reattempt, RTO or prepaid, enter the exact fields and
   send a proposal. A brand policy failure blocks the proposal. The customer uses Yes/No.
3. No or edited details withdraw the proposal with zero TMS mutation. A new proposal is required.
   An old browser confirmation button includes a revision check and cannot approve the new proposal. Signed WhatsApp interactive replies carry both conversation ID and proposal revision; stale/cross-case replies are ignored. Plain-text replies remain supported.
4. Yes runs the same strict payload validation, brand policy decision, TMS write, idempotency and
   independent GET verification used by AI. Only verified success closes the case and sends summary.
   Address can be kept open when another action is needed; the next action needs another confirmation.
5. Unknown writes stay HUMAN. Verify TMS update is a **read-only** reconciliation (never blind POST).
   Failed writes remain reviewable; do not resume AI while an unresolved action exists. If the
   provider never confirms an ambiguous result, manual external reconciliation is still required.
6. Brand Policies: structured allowed actions and per-brand documents are both enforced.
   Upload policy-only PDF, image or text. OCR of scanned pages/images, cleaning and chunking,
   Gemini embeddings, Chroma collection isolation. Failed uploads block writes until a successful
   upload completes. Long/unreadable policies fail explicitly. Existing pre-upgrade index contents
   are still retrieved, but V4 only maintains durable completeness counters for uploads after V4.
   The brand screen shows tracked upload status and chunk count. Documents are additive, not silently replaced. Review conflicting policies before use.
7. Alerts: shipment evidence includes explicit quantity, SKU/name, similar NDR shipments, COD
   compared with same-brand NDR history, repeated attempts and historical customer quantity.
   Isolation Forest uses available COD/attempt features and quantity when enough rows exist.
   Geographic prefix is only additional evidence where at least five earlier observations exist.
   Data is NDR history, not full order history; repeated shipment comparisons use NDR timestamps,
   not order-creation timestamps. Missing item quantity/SKU is not fabricated. No fraud inference
   or automatic cancellation. The scan is bounded to the latest 2,500 shipment snapshots;
   background scanning runs every five minutes, creates at most ten flagged open chats per run,
   and honors opt-out. New chat starts also check the current brand's available history.
8. On an anomaly prompt Yes allows normal recovery; No transfers to human without a mutation.
   Actual WhatsApp sending is disabled without configured credentials, the existing test allowlist,
   and a dedicated approved, no-variable reconfirmation template. A generic template is NOT used
   as a substitute. The web flow is independent of Meta. Accepted means Meta accepted a request,
   not confirmed customer delivery. The existing Exotel integration is unchanged.

## Actual tool flow
The Gemini contextual interpreter proposes structured fields; it cannot execute SQL or writes.
LangGraph calls the read-only interpretation/policy registry. A separate authorized policy tool
ranks brand chunks using embeddings, checks every stored chunk for hard restrictions and asks
Gemini for a bounded decision using safe action facts. Missing provider or unresolved conditions
fail closed. Java combines that decision with the structured brand allowlist before proposal and
again before mutation (including human actions). The current hard TMS constraints remain
today–3 days, no Sunday, allowed slots only, six-digit serviceable PIN, supported address fields,
COD-to-prepaid only, and RTO rather than refund/cancellation of commerce line items.
The existing TMS lookup, pincode, write and GET verification are the actual shipment tools.
Audit events show policy verdict, tool invocation, confirmation, provider status and closure.
Gemini does not directly execute a native write-tool call; Java dispatches typed tools after
consent. Human escalation and close are backend state transitions, never LLM claims.

## Local isolated testing (Mac terminal, project root)
```bash
python3 tests/integration/test_mock_end_to_end.py --build
```
This builds the new source with uniquely named images and runs fresh PostgreSQL, Redis,
AI, NDR and TMS services against a synthetic mock on an isolated Docker network. It does not
reuse or modify your currently running containers, real TMS, or persistent volumes.
It also builds the frontend. New isolated containers, volumes and temporary image tags are
removed afterward. Base images/build cache can remain. Expect 15/15 scenarios and 12 verified
durable TMS rows. Do not use the old no-argument test for this upgrade: it tests already-running
images and can therefore test old code. No Gemini/Meta keys are passed to the mock. Real Chroma is tested against a deterministic test-only embedding and policy provider; opposite brand documents must result in different actions. Signed synthetic Meta inbound callbacks exercise revision checks without outbound messages.

An optional real Gemini/Chroma smoke after deployment (Mac terminal; authenticates via existing
SSH key, no secrets printed, synthetic text and temporary Chroma directory only):
```bash
ssh -4 -i ~/Downloads/dellivery-key.pem ubuntu@13.60.169.22 \
  'sudo kubectl exec -i -n dellivery deployment/ai-intelligence -- python -' \
  < tests/integration/test_policy_provider.py
```

## Deployment
After isolated tests pass, inspect `git diff`, then commit and push. Existing GitHub Actions
runs Maven tests, Python unit/safety tests, React build and the isolated full-stack Docker regression before publishing four digest-pinned images
and updates the GitHub release. The existing EC2 systemd timer detects the successful release and
runs K3s rollouts. No manual Docker archive transfer needed. Changes to Kubernetes generator
do not automatically update existing deployment environment values; new defaults live in code.
To activate WhatsApp anomaly template after configuring Meta and confirming customer opt-in:
set META_ANOMALY_TEMPLATE_NAME and META_ANOMALY_TEMPLATE_LANGUAGE on ndr-operations using your
existing private configuration workflow. Template must explicitly ask for order reconfirmation,
with no variables. Never share access keys or send to arbitrary numbers.
ANOMALY_AUTO_ENABLED=false disables scheduled scan (per-chat checks remain).
For the current single-node 4GiB deployment, watch memory, CPU and logs during the first scan.

## Limitations
- No real TMS writes were made by this upgrade author.
- No live deployment performed here. Docker/Maven full build and actual provider tests need to
  run on the Mac/CI/AWS. The test suite is provided for this. Actual brand policy documents and
  original TMS item coverage must be checked before claiming production compliance.
- The isolated automated tests do not prove Meta delivery or real Gemini availability. The CI gate is configured but the full suite has not been run in this authoring environment. The deployed link's existing
  authentication/TLS and operator account model are unchanged; verify access controls and TLS
  before exposing customer PII. Contextual extraction may submit address text to Gemini with
  the existing opt-in setting. Phone, email, obvious API secrets and links are redacted.
- Changing quantity, refunds, discounts, unverified cancellations or commercial modifications
  are not supported write tools. Brand policies cannot expand TMS hard constraints.
- Backup is source only, not database rollback. V4 is additive; rollback of app images does not
  delete migrated data or undo prior confirmed TMS actions. Never reset the live database.
