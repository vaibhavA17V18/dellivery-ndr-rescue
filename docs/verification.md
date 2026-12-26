# Verification checklist
1. Maven both Java services, Docker compose config, startup, Flyway V3.
2. Check Redis PONG and TMS / NDR health inside network. Poll two cycles then count duplicate and missing event/case IDs. Do not delete volumes.
3. Create sandbox NDR; use exact evaluation routes with same key; assert TMS reattempt/address/payment/RTO/opt-out transaction result and timeline. Retry identical action after lost response; verify one TMS change. Confirm Sunday / >3 days invalid, pincode invalid/serviceable, STOP suppresses reminder. 
4. Check Hindi, Tamil and Hinglish messages, not-ordered/refusal/abuse, off-topic, refund request and missing language. Review actual outcome accuracy with 300 local gold cases.
5. Open chat via UI; take over, send operator message, resume. Test opt-out during human mode; pause during inference. TMS writes already started can't be canceled.
6. Confirm brand action restriction, language list, separate brand vectors, upload policy (no PII); confirm actual Gemini calls using approved account.
7. Use a consenting allowlisted test number to test Meta template + signed inbound and Exotel call request. Never use pilot numbers for real outbound. Provider accepted does not prove delivered.
8. Confirm public HTTPS and incognito test login, exact test hooks enabled only for evaluation; review git diff and history for secrets.
9. Test API 429/5xx, lost response after write, Redis restart, interruption during outbox delivery and worker concurrency. These remain unverified in this bundle.
