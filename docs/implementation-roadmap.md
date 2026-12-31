# Implementation Roadmap

1. Foundation: project layout, infrastructure, database schemas, chat API, graph skeleton and React shell.
2. Identity and domain: tenant-aware identity, RBAC/data scope, customer/vehicle/appointment/repair/parts CRUD.
3. Agent runtime: intent + parameter collection + skill registry + tool registry + graph routing.
4. Knowledge: LlamaParse ingestion, chunk/version lifecycle, hybrid retrieval, citations and evaluation.
5. Workflow reliability: persisted graph/task state, confirmation, pause/resume, retry, idempotency, compensation and human handoff.
6. Integrations: Spring AI Function Calling and MCP adapters.
7. Production hardening: security, observability, prompt-injection defense, load tests and runbooks.
