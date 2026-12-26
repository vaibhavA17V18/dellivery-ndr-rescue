# Discovery — Dellivery NDR Rescue
## Users and current process
Operations teams manually contact customers after failed cash-on-delivery attempts, gather corrections, and update the transport management system (TMS). Customers need an understandable, low-friction path to receive, reschedule or decline their shipment. Brands need controlled actions, language preferences and operational visibility.

Pilot evidence: 2,000 failed delivery events and 300 labelled conversations; five reasons, four conversation languages. 613 events lack a preferred language. No successful delivery denominator is provided. The brief estimates ₹150–₹200 per RTO and roughly 18% first-attempt COD failures; do not extrapolate pilot counts into rates.

## Scope
Poll the sandbox, paginate, retry transient errors, share a per-key limiter, persist and deduplicate events, create recovery cases; resolve via multilingual chat, validate dates and pincodes, send structured TMS updates with stable idempotency keys; opt out, human takeover, timeline, dashboard, and exact eval routes. Brand-specific allowed actions/languages are authoritative. Web chat is the default live demonstration channel. Optional real WhatsApp and Exotel require consent, approved test numbers and credentials.

## Out of scope
No actual refunds, discounts, payment completion guarantees, delivery time guarantees, or unapproved outreach. No model fine-tuning. No claims of confirmed deliveries from a scheduled attempt; no production customer data or credentials in Git. ML flags unusual aggregate counts, not a trained delivery success predictor.

## Metrics and initial hypotheses
- Contacted: conversations with outbound messages; resolved: terminal cases.
- Rescue action rate: confirmed reattempt/address actions divided by contacted conversations. Report confirmed delivery rate separately if TMS later supplies final delivery evidence.
- RTO rate: actual RTO shipments / relevant shipment cohort; compare with baseline, once denominator available.
- Reattempt success: delivered after reattempt / reattempted shipments, measured from actual TMS outcomes.
- Time to first contact and resolution, opt-outs, manual takeovers, TMS write uncertainty, 429/5xx, duplicates, per-language accuracy and actual cost / confirmed rescue.
- Week 1: pilot with small consenting cohort, measure daily; compare to manual process, inspect wrong schedules and opt-outs immediately.

## Risks, mitigations
Sandbox failures and lost write acknowledgements: retry stable keys, never claim success until confirmed. Missing language: infer locally, offer escalation. Personal data: keep local, no raw LLM input, avoid raw logs, restrict API access. Untrusted policies: structured allowlist takes precedence; retrieved prohibitions can only restrict. Human intervention: pause before starting another action; an already-started external write cannot be canceled. Costs/availability: credentials and quotas are separate from code, validate before live rollout. 
