# Architecture

## Pattern
Single domain-aware Agent + discoverable Skills + deterministic Workflows + governed Tools + RAG/MCP. LangGraph4j owns state transitions; Spring AI owns model/vector integration; application services enforce business invariants.

## Bounded contexts
- Sales: vehicle discovery, model comparison, quotations and test-drive appointments.
- After-sales: maintenance advice, repair intake, workshop appointment and repair-order status.
- Customer & vehicle: customer profile, VIN/plate resolution and service history.
- Parts: compatibility, stock and price lookup.
- Knowledge: versioned SOP, vehicle manuals, warranty and policy documents.

## Data ownership
- PostgreSQL: business truth, conversations, workflow tasks, confirmations, audit and knowledge metadata.
- Redis: bounded recent conversation cache and ephemeral locks.
- Milvus: embeddings and semantic retrieval only; never the source of truth for business records.

## Safety boundaries
1. The model may propose an action; Java services validate it.
2. Tenant, role, data-scope and resource ownership are checked server-side.
3. Booking, quote acceptance and order changes require explicit confirmation.
4. Tool calls use schemas, idempotency keys, timeouts and audit records.
5. Long workflows persist task/step state and pause for input, confirmation or human review.
