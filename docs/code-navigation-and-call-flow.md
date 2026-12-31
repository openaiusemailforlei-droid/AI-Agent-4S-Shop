# Code navigation and call-flow reference

This document maps the current Java implementation. Java methods are documented
with their caller, input parameters, output/side effects and important exceptions.

## 1. Synchronous chat call chain

1. React frontend/src/App.tsx sends POST /api/v1/chat.
2. ChatController.chat(ChatRequest) validates the HTTP body and delegates.
3. ChatApplicationService.chat(ChatRequest) persists the user message.
4. ConversationMapper.findTenantIdByCode(String) resolves the demo tenant.
5. ConversationMapper.upsertSession(UUID, UUID) ensures the conversation row.
6. ConversationMapper.insertMessage(UUID, String, String) writes the user message.
7. WorkflowTaskMapper.insertTask(...) creates a durable RUNNING task.
8. AgentOrchestrator.run(ChatRequest) invokes the compiled LangGraph4j graph.
9. Graph node understand calls SkillRegistry.resolve(String).
10. SkillRegistry uses metadata loaded by SkillMapper.findEnabledSkills().
11. Graph node policy marks this prototype request as read-only.
12. Graph node respond calls AgentOrchestrator.composeAnswer(AgentState).
13. If an LLM is configured, Spring AI receives the selected Skill metadata and
    the explicitly registered DealershipReadTools instance.
14. A selected model tool calls DealershipReadTools -> DealershipQueryService
    -> DealershipQueryMapper -> DealershipQueryMapper.xml -> PostgreSQL.
15. Spring AI passes tool output back to the model to produce the final answer.
16. WorkflowTaskMapper.completeTask(...) changes the task to COMPLETED.
17. ConversationMapper.insertMessage(...) persists the assistant response.
18. ConversationMemoryService.append(...) updates the Redis recent-message cache.
19. ChatController returns ChatResponse to React.

The returned task ID is the PostgreSQL workflow.task primary key.
The external session key is deterministically mapped to a tenant-scoped UUID.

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
- Milvus: vector retrieval target; document chunk ingestion and filtered retrieval
  are still being implemented.
- LlamaParse: external document parsing adapter; parsed Markdown is not yet
  automatically published to the knowledge base.
- LangGraph4j: orchestration graph; durable checkpoint/resume is still pending.

## 4. Current safety boundary

- Four registered Spring AI tools are read-only.
- No booking, order update, inventory adjustment or customer mutation tool is exposed.
- Inventory quantity is a database snapshot, not a reservation or stock lock.
- Demo tenant and sample data are synthetic.
- Current security configuration is a development baseline, not production IAM.
