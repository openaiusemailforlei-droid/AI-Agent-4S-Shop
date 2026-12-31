# Code navigation and call-flow reference

This document records the current implementation. Java methods are expected to
document their caller, input parameters, return value or side effect, and relevant
exceptions. SQL is kept in MyBatis XML.

## 1. Login call chain

1. React `frontend/src/App.tsx` sends `POST /api/v1/auth/login` with tenant code,
   username and password.
2. `AuthController.login(LoginRequest)` delegates to `AuthenticationService.login`.
3. `AuthMapper.findByUsername` loads the tenant-scoped user, BCrypt hash and roles.
4. `AuthenticationService` verifies the password and asks `JwtTokenService` to
   issue a short-lived access token.
5. React stores the token in sessionStorage and sends it as a Bearer token.
6. `JwtAuthenticationFilter` validates the signature and expiry, then places an
   `AuthenticatedUser` in Spring Security's `SecurityContext`.

## 2. Chat call chain (SSE path used by React)

1. React sends `POST /api/v1/chat/stream` with `sessionId` and `message`.
2. `ChatController.stream(ChatRequest)` validates the request and calls
   `ChatApplicationService.stream`.
3. `AsyncConfig.agentExecutor` runs the request on a bounded worker pool and
   propagates the authenticated SecurityContext.
4. `ChatApplicationService.chat` obtains tenant/user IDs from
   `AuthenticatedUserContext.requireUser()`; it never trusts tenant or role
   values from the browser or LLM.
5. `toInternalSessionId(user, externalSessionId)` derives a deterministic UUID
   from tenant ID + user ID + browser session key.
6. `ConversationMapper.findSessionSummary` loads long-term memory from PostgreSQL.
7. `buildRecentHistory` first reads the Redis recent-message list; on cache miss
   it falls back to `ConversationMapper.findRecentMessages`. It limits the prompt
   history to the latest 10 turns, each at most 1,000 characters and 6,000
   characters total.
8. `persistMessage` calls `ConversationMapper.upsertSession` and
   `ConversationMapper.insertMessage` to persist the incoming user turn.
9. `createTask` calls `WorkflowTaskMapper.insertTask`; the durable task is created
   before the Agent graph starts.
10. `AgentOrchestrator.run(request, summary, recentHistory, listener)` invokes the
    LangGraph4j StateGraph.
11. Every graph node calls `AgentState.notifyProgress`. The listener first calls
    `recordTaskStep` -> `WorkflowTaskMapper.startTaskStep` ->
    `WorkflowTaskMapper.xml` -> PostgreSQL, then forwards a `progress` SSE event.
12. After graph completion, the application persists the assistant message,
    updates the task to `COMPLETED` or `WAITING_USER_INPUT`, marks running steps
    completed and refreshes the long-term summary when the message-count threshold
    is reached.
13. React parses actual newline-delimited SSE frames. A `task` event appends the
    assistant response; a `done` event closes the stream.

## 3. LangGraph4j node order

| Order | Node | Main responsibility | Input | Output / next action |
|---|---|---|---|---|
| 10 | INTENT_RECOGNITION | `SkillRegistry.resolve(message)` | user message, Skill catalogue | intent, Skill ID, required fields |
| 20 | PARAMETER_VALIDATION | `findMissingFields` | Skill required fields + message | missing field list, needsUserInput |
| 30 | ASK_USER | `buildClarificationQuestion` | missing field identifiers | clarification answer when fields are missing |
| 40 | AUTHORIZATION | `AuthenticatedUserContext.requireUser` | verified JWT principal | authorization status |
| 50 | WORKFLOW_EXECUTION | `composeAnswer` | Skill, user request, long/short memory | tool-backed or model-generated answer |
| 60 | RESULT_VALIDATION | answer/status checks | generated answer | final answer and task status |

Current graph execution is read-only. A request missing required vehicle or business
fields returns `WAITING_USER_INPUT`; it does not guess the missing VIN, plate,
model-year, mileage or appointment time.

## 4. Read-only business tool call chains

| Spring AI tool | Tool method | Application service | Mapper method | SQL file |
|---|---|---|---|---|
| vehicle_model_search | `DealershipReadTools.searchVehicleModels` | `DealershipQueryService.searchVehicleModels` | `DealershipQueryMapper.searchVehicleModels` | `DealershipQueryMapper.xml` |
| vehicle_lookup | `DealershipReadTools.lookupVehicle` | `DealershipQueryService.searchVehicles` | `DealershipQueryMapper.searchVehicles` | `DealershipQueryMapper.xml` |
| repair_order_lookup | `DealershipReadTools.lookupRepairOrder` | `DealershipQueryService.searchRepairOrders` | `DealershipQueryMapper.searchRepairOrders` | `DealershipQueryMapper.xml` |
| parts_search | `DealershipReadTools.searchParts` | `DealershipQueryService.searchParts` | `DealershipQueryMapper.searchParts` | `DealershipQueryMapper.xml` |
| maintenance_plan_lookup | `DealershipReadTools.getMaintenancePlan` | `DealershipQueryService.findMaintenancePlans` | `DealershipQueryMapper.findMaintenancePlans` | `DealershipQueryMapper.xml` |
| knowledge_search | `DealershipReadTools.searchKnowledge` | `KnowledgeRetrievalService.search` | `KnowledgeMapper.findKnowledgeBaseId/findPublishedSources` | `KnowledgeMapper.xml` |

Every business query obtains the tenant from the verified principal and passes it
as an explicit SQL parameter. Role checks are performed in the application service.

## 5. Knowledge ingestion and retrieval

### Ingestion
1. `KnowledgeController.ingest` receives multipart file, domain and version.
2. `DocumentIngestionService.ingest` checks STORE_MANAGER/GROUP_ADMIN role.
3. `LlamaParseClient.parse` submits the file and polls the provider job.
4. Markdown is split into overlapping chunks.
5. `KnowledgeMapper.insertDocument/insertChunk` stores DRAFT metadata and chunks.
6. Spring AI `VectorStore.add` writes chunk vectors to Milvus when configured.
7. `KnowledgeMapper.updateIndexStatus` records INDEXED/PENDING/FAILED.
8. An operator calls `POST /api/v1/knowledge/{id}/publish`; only indexed DRAFT
   documents can be published.
9. `AuditService.record` writes the ingest/publication/revocation action to
   `audit.event` through `AuditMapper.xml` in the same PostgreSQL transaction.

### Retrieval
1. The LLM selects `knowledge_search`.
2. `KnowledgeRetrievalService.search` builds a Milvus filter from the authenticated
   tenant, knowledge-base ID and optional domain.
3. Milvus returns semantic candidate chunks.
4. PostgreSQL `findPublishedSources` revalidates tenant ID, knowledge-base ID,
   publication status and effective dates. Vector metadata is not trusted as
   authorization evidence.
5. The tool returns the chunk plus source title, filename, version and authority.
6. Revoked, expired and DRAFT documents are excluded even if their vectors remain
   physically stored in Milvus.

## 6. Knowledge catalogue UI call chain

1. React switches to the Knowledge view and sends `GET /api/v1/knowledge`.
2. `KnowledgeController.list` delegates to `KnowledgeLifecycleService.list`.
3. The service checks the authenticated staff role and reads tenant ID from JWT.
4. `KnowledgeMapper.findDocumentsForTenant` executes the tenant-filtered query in
   `KnowledgeMapper.xml`, joining the owning knowledge base for its domain.
5. React displays document version, lifecycle state and vector-index state.
6. Upload sends multipart `POST /api/v1/knowledge/ingest`; publication and
   revocation call the matching lifecycle endpoints. Only DRAFT + INDEXED
   documents expose a Publish action; only PUBLISHED documents expose Revoke.

## 7. Persistence and runtime boundaries

- PostgreSQL: IAM, dealership business truth, durable conversations, tasks/steps,
  Skill catalogue, document/chunk metadata, publication lifecycle and audit schema.
- Redis: short-lived recent conversation cache; PostgreSQL is the fallback.
- Milvus: semantic vector candidates only; PostgreSQL is the authorization and
  publication source of truth.
- LlamaParse: external parsing provider; its API key remains server-side.
- LangGraph4j: in-process graph orchestration. Durable checkpoint/replay and
  human-assisted resume remain future work.

## 8. Task centre call chain

1. React Task Centre sends `GET /api/v1/tasks?limit=50` with the Bearer token.
2. `TaskController.list` delegates to `WorkflowTaskQueryService.listRecentTasks`.
3. The service obtains tenant ID and user ID from the verified JWT principal.
4. `WorkflowTaskQueryMapper.findRecentTasks` joins `workflow.task` to
   `agent.conversation_session` and filters by both tenant ID and session owner.
5. The API returns at most 100 newest task summaries; React displays request,
   status, answer/error code and task ID.

## 9. Current safety boundary

- Only read-only business tools are registered.
- No booking, order update, inventory adjustment or customer mutation tool exists.
- Inventory quantity is a database snapshot, not a stock reservation.
- The demo tenant and all seed records are synthetic.
- JWT login, tenant identity and role checks are implemented. Refresh-token
  rotation, password reset, production secrets, audit event coverage and
  deployment hardening remain future work.
