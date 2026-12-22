# Dellivery NDR Rescue

An AI-powered delivery recovery platform designed to reduce Return to Origin (RTO) rates by resolving failed first-attempt deliveries through intelligent customer conversations and operational automation.

**Competition:** AccioJob India AI Open — Round 2 Build

**Development status:** In progress

## Problem Statement

Failed Cash on Delivery (COD) deliveries create operational overhead, additional logistics costs and avoidable returns. Manual customer outreach limits the speed and scalability of delivery recovery.

## Project Objectives

- Automate Non-Delivery Report (NDR) resolution.
- Support multilingual customer conversations.
- Enable delivery rescheduling, address correction and supported payment-mode changes.
- Integrate with the Transportation Management System (TMS).
- Provide operational visibility and human intervention.
- Ensure secure, auditable and policy-compliant AI actions.

## Proposed Technology Stack

| Layer | Technology |
|---|---|
| Frontend | React, TypeScript, Tailwind CSS |
| Backend | Java, Spring Boot, Python, FastAPI |
| AI Orchestration | LangChain, LangGraph |
| LLM | Google Gemini |
| Retrieval | ChromaDB, Gemini Embeddings |
| Database | PostgreSQL |
| Caching and Background Jobs | Redis, Celery |
| API Gateway | Kong |
| Messaging | Meta WhatsApp Cloud API |
| Voice Integration | Exotel |
| Containerization | Docker, Docker Compose |
| Deployment | AWS EC2, K3s |
| CI/CD | GitHub Actions, GHCR |

## Development Roadmap

- [x] Development environment setup
- [x] Git and GitHub configuration
- [ ] Repository foundation
- [ ] Data exploration and requirement analysis
- [ ] Detailed architecture design
- [ ] Infrastructure and service initialization
- [ ] TMS integration
- [ ] Business logic and security
- [ ] AI agent, RAG and tool calling
- [ ] Machine learning feasibility and implementation
- [ ] Operations console and customer interface
- [ ] Messaging and voice integrations
- [ ] Evaluation and testing
- [ ] Production deployment
- [ ] Final documentation

## Data Privacy and Security

Restricted competition datasets, customer information, credentials and sensitive analysis outputs are excluded from version control.

AI-generated actions will be subject to deterministic business policy validation and authorization.

## Documentation

Detailed architecture, discovery findings, API contracts, setup instructions, evaluation results and AI usage records will be added throughout development.

## Author

Vaibhav Deshmukh

Built for the AccioJob India AI Open.
