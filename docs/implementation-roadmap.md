# Implementation Roadmap

## Delivered in the current branch

1. Java 21 / Spring Boot 3.5.7 / Spring MVC project foundation.
2. PostgreSQL schemas and synthetic 4S dealership seed data.
3. JWT login, tenant principal, role checks and React login page.
4. PostgreSQL-backed Skill registry and required-field metadata.
5. LangGraph4j intent -> parameter validation -> clarification -> authorization
   -> read-only execution -> result validation flow.
6. Spring AI read-only tools for vehicle, repair order, parts, maintenance plan
   and enterprise knowledge retrieval.
7. Durable PostgreSQL conversation messages, bounded Redis recent memory and
   periodic long-term conversation summaries.
8. LlamaParse document ingestion, PostgreSQL chunk metadata, Milvus indexing,
   DRAFT/PUBLISHED/REVOKED lifecycle and tenant/publication revalidation.
9. SSE graph-stage progress and PostgreSQL workflow.task_step records.
10. React/TypeScript chat workspace and GitHub Actions CI.

## Remaining engineering work

1. Explicit confirmation endpoints and pending-confirmation records for write
   actions; implement booking/order/inventory writes only after approval.
2. Durable LangGraph checkpoint/replay, task resume, retry policy, idempotency,
   compensation and human handoff.
3. Transactional outbox and asynchronous Milvus re-index/reconciliation worker
   to recover from partial vector-index outages.
4. Hybrid lexical + vector retrieval, reranking, citation propagation to the
   final ChatResponse, and knowledge evaluation datasets.
5. Customer ownership/data-scope rules beyond tenant-level isolation.
6. MCP client/server integration with tool schema validation, permission checks,
   call auditing and timeout/circuit-breaker policy.
7. Token-level LLM streaming, observability, prompt-injection defenses, load
   tests, secret rotation and production deployment runbooks.
