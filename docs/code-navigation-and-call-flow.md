# Code navigation and call-flow reference

This document maps the current Java implementation. Java methods are documented
with their caller, input parameters, output/side effects and important exceptions.

## 1. Synchronous chat call chain

1. React frontend/src/App.tsx sends POST /api/v1/auth/login with tenantCode, username and password.
2. AuthController.login(LoginRequest) delegates to AuthenticationService.login.
3. AuthMapper.findByUsername(tenantCode, username) loads the account and assigned roles.
4. AuthenticationService verifies the BCrypt hash and calls JwtTokenService.issueToken.
5. React stores the short-lived access token for the current browser session.
6. React sends POST /api/v1/chat with an Authorization: Bearer header.
7. JwtAuthenticationFilter validates the signature and installs AuthenticatedUser in SecurityContext.
8. ChatController.chat(ChatRequest) validates the body and delegates.
9. ChatApplicationService.chat(ChatRequest) obtains tenantId and userId from AuthenticatedUserContext.
10. ConversationMapper.upsertSession(UUID, UUID, UUID) ensures the user-owned conversation row.
11. ConversationMapper.insertMessage(UUID, String, String) writes the user message.
12. WorkflowTaskMapper.insertTask(...) creates a durable RUNNING task.
13. AgentOrchestrator.run(ChatRequest) invokes the compiled LangGraph4j graph.
14. Graph node understand calls SkillRegistry.resolve(String).
15. SkillRegistry uses metadata loaded by SkillMapper.findEnabledSkills().
16. Graph node policy marks the request as read-only.
17. Graph node respond calls AgentOrchestrator.composeAnswer(AgentState).
18. If an LLM is configured, Spring AI receives selected Skill metadata and
    the explicitly registered DealershipReadTools instance.
19. A selected model tool calls DealershipReadTools -> DealershipQueryService
    -> DealershipQueryMapper -> DealershipQueryMapper.xml -> PostgreSQL.
20. Spring AI passes tool output back to the model to produce the final answer.
21. WorkflowTaskMapper.completeTask(...) changes the task to COMPLETED.
22. ConversationMapper.insertMessage(...) persists the assistant response.
23. ConversationMemoryService.append(...) updates the Redis recent-message cache.
24. ChatController returns ChatResponse to React.

The returned task ID is the PostgreSQL workflow.task primary key.
The external session key is deterministically mapped to a tenant- and user-scoped UUID.

## 2. Read-only tool query chains

| Tool name | Java method | Application service | Mapper method | SQL |
|---|---|---|---|---|
| vehicle_lookup | DealershipReadTools.lookupVehicle | DealershipQueryService.searchVehicles | DealershipQueryMapper.searchVehicles | DealershipQueryMapper.xml |
| repair_order_lookup | DealershipReadTools.lookupRepairOrder | DealershipQueryService.searchRepairOrders | DealershipQueryMapper.searchRepairOrders | DealershipQueryMapper.xml |
| parts_search | DealershipReadTools.searchParts | DealershipQueryService.searchParts | DealershipQueryMapper.searchParts | DealershipQueryMapper.xml |
| maintenance_plan_lookup | DealershipReadTools.getMaintenancePlan | DealershipQueryService.findMaintenancePlans | DealershipQueryMapper.findMaintenancePlans | DealershipQueryMapper.xml |

Every SQL query requires an explicit tenant UUID. The prototype resolves it from
the fixed synthetic DEMO-4S tenant. Production code must resolve tenant identity
from a verified authenticated principal, never from model output or a client field.

## 3. Persistence boundaries

- PostgreSQL: conversation sessions/messages, workflow tasks, Skill catalogue,
  dealership master data and knowledge metadata.
- Redis: bounded recent-message cache only; not the durable source of truth.
- Milvus: vector retrieval target with tenant/knowledge-base/domain filters.
- LlamaParse: external parsing adapter; parsed Markdown and chunks are persisted,
  indexed when embedding services are configured, and kept in DRAFT until publication.
- LangGraph4j: orchestration graph; durable checkpoint/resume is still pending.

## 4. Current safety boundary

- Four registered Spring AI tools are read-only.
- No booking, order update, inventory adjustment or customer mutation tool is exposed.
- Inventory quantity is a database snapshot, not a reservation or stock lock.
- Demo tenant and sample data are synthetic.
- JWT login, tenant context and role checks are implemented. Refresh-token rotation,
  password reset and deployment secret management remain production hardening tasks.
