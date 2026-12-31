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

PostgreSQL executes initialization scripts in filename order:

- 001_schema.sql: base schemas and core business tables
- 002_agent_capabilities_and_execution.sql: Skill/tool catalogue, workflow execution and knowledge chunks
- 003_demo_business_data.sql: synthetic customer, vehicle, repair order, part and maintenance data
- 004_knowledge_index_status.sql: document indexing lifecycle fields
- 005_demo_login.sql: local demo login account and roles
- 006_skill_required_fields.sql: required-field metadata for Agent clarification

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

The current SSE endpoint sends task completion events. Token-level and graph-node
progress streaming is a planned workflow enhancement.

## Current implemented scope

- LangGraph4j single-Agent graph with Skill recognition.
- Skill metadata loaded from PostgreSQL for progressive disclosure.
- PostgreSQL durable conversation messages and task lifecycle records.
- Redis bounded recent-message cache.
- Four Spring AI read-only business tools: vehicle lookup, repair order lookup,
  parts search and maintenance-plan lookup.
- Tenant-scoped MyBatis XML queries.
- LlamaParse REST API adapter.
- React chat workspace and CI build workflows.

Business write operations remain disabled. Appointment creation, order changes,
inventory mutations, confirmation/resume and durable graph checkpointing are not
yet enabled. JWT login, tenant scoping and role checks are implemented as the
current IAM baseline; refresh-token rotation, password reset and production
secret management remain deployment hardening tasks.

## Code documentation standard

Every service, controller, mapper and tool method documents:
- caller / invocation point;
- input parameters and their meaning;
- return value or externally visible side effect;
- important state transitions and exception behavior.

All SQL statements belong in MyBatis XML files. Do not embed SQL in Java methods.

See docs/code-navigation-and-call-flow.md, docs/architecture.md, and
docs/knowledge-ingestion.md.
