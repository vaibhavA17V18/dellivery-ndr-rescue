# Diagrams
See the Mermaid architecture diagram and data model in ../../ARCHITECTURE.md. TMS polling -> TMS schema -> authenticated outbox -> NDR inbox -> cases -> AI interpretation with policy retrieval -> NDR action validation -> idempotent TMS write. Ops and chat enter through Kong.
