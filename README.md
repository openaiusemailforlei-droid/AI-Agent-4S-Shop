# AI Agent 4S Shop

Enterprise-oriented Java AI assistant for 4S dealership pre-sales and after-sales workflows.

## Technology stack

- Java 21, Spring Boot 3.5.7, Spring MVC
- LangGraph4j 1.9.15 for Agent orchestration
- Spring AI 1.1.0 for model access and function/tool calling
- MyBatis 3.0.4 with XML-only SQL
- PostgreSQL, Redis, Milvus, LlamaParse
- React, TypeScript, Vite
- Resilience4j and SSE

## Local development

### 1. Start infrastructure and initialize sample data

```bash
docker compose up -d
```

PostgreSQL executes initialization scripts in filename order on the first database
initialization. If you already created the local database before adding a new
migration, reset the local development volume to apply the full current schema
(this deletes only the local demo database):

```bash
docker compose down -v
docker compose up -d
``

Initialization scripts run in this order:

- 001_schema.sql: base schemas and core business tables
- 002_agent_capabilities_and_execution.sql: Skill/tool catalogue, workflow execution and knowledge chunks
- 003_demo_business_data.sql: synthetic customer, vehicle, repair order, part and maintenance data
- 004_knowledge_index_status.sql: document indexing lifecycle fields
- 005_demo_login.sql: local demo login account and roles
- 006_skill_required_fields.sql: required-field metadata for Agent clarification
- 007_vehicle_model_catalog.sql: synthetic pre-sales model catalogue (not OEM pricing or availability)
- 008_workflow_reliability.sql: durable attempts, checkpoints, human handoff, compensation and outbox schema

All sample records belong to the synthetic DEMO-4S tenant.

Local demo login:
- Tenant: DEMO-4S
- Username: demo.admin
- Password: DemoAdmin!2026

Change the demo password and JWT secret before any deployment.

### 2. Start backend

```bash
mvn spring-boot:run
```

Backend: http://localhost:8080  
Health: http://localhost:8080/actuator/health

To enable model responses, configure SPRING_AI_OPENAI_API_KEY (or the Spring AI
property spring.ai.openai.api-key) and optionally OPENAI_MODEL.
LlamaParse requires LLAMA_CLOUD_API_KEY.

### 3. Start frontend

```bash
cd frontend
npm install
npm run dev
```

Frontend: http://localhost:5173

## Main chat API

- POST /api/v1/chat: synchronous chat response
- POST /api/v1/chat/stream: SSE task completion events

The SSE endpoint publishes graph-node progress events while LangGraph4j executes,
then sends the durable task response and a done event. Token-level model streaming
is not enabled yet.

## Current implemented scope

- LangGraph4j single-Agent graph with Skill recognition and deterministic read-only
  database lookup fallback for vehicle, repair, parts and maintenance requests
  when no chat-model API key is configured.
- Skill metadata loaded from PostgreSQL for progressive disclosure.
- PostgreSQL durable conversation messages and task lifecycle records.
- Synthetic pre-sales vehicle catalogue with tenant-scoped search.
- Redis bounded recent-message cache.
- Spring AI read-only business tools: vehicle-model catalogue, vehicle lookup,
  repair order lookup, parts search, maintenance-plan lookup and knowledge search.
- Tenant-scoped MyBatis XML queries.
- LlamaParse ingestion into PostgreSQL document/chunk metadata and Milvus vectors.
- Audit events for knowledge ingestion, publication and revocation.
- RAG source citations propagated into ChatResponse and displayed below assistant answers.
- DRAFT -> PUBLISHED -> REVOKED knowledge lifecycle with PostgreSQL tenant,
  publication and effective-date checks after Milvus similarity search.
- Bounded recent conversation history, durable PostgreSQL fallback and periodic
  LLM-generated long-term summaries.
- SSE graph-stage progress plus durable workflow.task_step lifecycle records.
- React JWT login, SSE chat workspace, authenticated task centre and visible
  Agent progress.
- Tenant- and user-scoped human handoff request API for failed or clarification-waiting
  tasks, plus a staff-only open-handoff inbox API. Task transition and handoff insert
  are committed in one PostgreSQL transaction.
- CI build workflows for backend and frontend.

Business write operations remain disabled. Appointment creation, order changes,
inventory mutations, confirmation APIs, staff handoff resolution/resume, automatic
retry workers, compensation execution and durable LangGraph checkpoint/replay are
not yet enabled. Human handoff request and staff inbox APIs are implemented for
eligible FAILED or WAITING_USER_INPUT tasks; they do not interrupt a currently
running graph and do not resume a task. The workflow reliability schema persists
attempt history, checkpoint payloads, compensation instructions and outbox events,
but schema rows alone do not execute retries or guarantee exactly-once external
side effects. RAG ingestion is a synchronous
DRAFT pipeline; a production outbox/re-index worker is still needed to guarantee
recovery from partial Milvus outages. JWT login, tenant scoping and role checks are implemented as the
current IAM baseline; refresh-token rotation, password reset and production
secret management remain deployment hardening tasks.

## Code documentation standard

Every service, controller, mapper and tool method documents:
- caller / invocation point;
- input parameters and their meaning;
- return value or externally visible side effect;
- important state transitions and exception behavior.

All SQL statements belong in MyBatis XML files. Do not embed SQL in Java methods.

See docs/code-navigation-and-call-flow.md, docs/architecture.md,
docs/knowledge-ingestion.md, and docs/workflow-reliability-and-recovery.md.
