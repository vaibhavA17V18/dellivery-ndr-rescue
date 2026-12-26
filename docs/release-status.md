# Complete source release — 26 December 2026

This release preserves the current uploaded modular source and restores documentation, original analytics scripts and repository configuration from prior project snapshots. It includes the three services, PostgreSQL migrations, Redis, Kong, React, CI, Kubernetes generation, all available project tests and configuration templates. Empty planned directories are preserved; their existence does not establish feature completion.

## Recovery corrections
- Existing case priority and ingestion behavior retained. No applied migration modified.
- Automatic language adaptation and field collection retained from the earlier patch (English, Hindi, Hinglish and Tamil, subject to brand configuration).
- Confirmed writes use durable action identity and external shipment read-back. A temporary provider error is not success and does not immediately transfer the case to a human.
- Pending recovery is time-budgeted (15 minutes, with bounded backoff and provider Retry-After); up to six actual attempts may use the same action key, and reconciliation continues after the POST budget. Confirmed rejections are not retried blindly; 400/422 address rejections request corrected details. The provider can still reject a currently valid request or stay unavailable. Pending actions with an existing human owner are not silently reopened.
- Stored brand policy prohibitions can be checked locally when the embedding API is unavailable; a policy store failure still blocks action, and normal vector retrieval remains when available.
- The live integration test supports explicit existing seeded mock case selection, verifies eligibility with GET before opening conversations, and prints safe diagnostics on failure. It does not fabricate success.

## Evidence and limits
The user's most recent run passed application smoke and handoff read-only checks; the seeded live test passed case selection, language switching and partial address handling but reached human review after confirmation. The exact handoff reason was not supplied; the new release addresses premature retry exhaustion and exposes the underlying reason. External POST endpoints for mock tenant and event creation repeatedly returned HTTP 500. No assurance can be given that upstream writes will succeed. This workspace lacks Maven, Docker and a live TMS connection: the modified Java sources and full Docker integration are not verified here. Python tests and source syntax are checked. The separate real Gemini, Meta WhatsApp, Exotel, voice flow, full 300-case evaluation, actual delivery recovery, AWS/Kubernetes live deployment and public availability require provider credentials, permissions, real testing and deployment. The Exotel configured call request is not a verified conversational voice agent. No arbitrary-language guarantee.

Existing private .env, raw competition datasets, Git metadata, installed dependencies and database volumes are not distributed: installer preserves them. Rotate previously shared credentials before public deployment. No automatic Git commit or push.
