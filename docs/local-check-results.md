# Release verification
## Previously observed on Vaibhav's Mac
- Feature 1: 2,000 NDR events and cases, zero duplicates or missing cases; 8 Java and 7 integration checks passed.
- Earlier integrated release: 12 unit checks, six smoke checks, seven running containers; 5 Flyway migrations applied.
Those results do not certify this changed modular release.

## This modular release: checks actually run
- 13 Python local unit/safety/module tests passed (7 + 3 + 3).
- 47 Java files parsed by the JDK compiler parser (syntax only; not a Maven compile).
- 60 Python, 5 YAML, 2 JSON and 2 XML files parsed; plain frontend JS passed Node syntax checks.
- All 205 supplied project paths exist; all 5 existing migration files byte-for-byte unchanged.
- Maven/Docker and React JSX compilation, provider credentials, live write-back, 300-conversation evaluation, cloud deployment and hidden evaluations remain to be verified.
- Exotel initiates an outbound call with a configured provider flow; this does not constitute a tested two-way voice agent. Gemini classification uses reduced tokens and RAG; actual shipment mutations remain deterministic Java operations. The ML anomaly detector is exploratory and needs validation.
