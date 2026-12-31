package com.foursshop.agent.application;

import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import com.foursshop.agent.domain.agent.AgentOrchestrator;
import com.foursshop.agent.infrastructure.memory.ConversationMemoryService;
import com.foursshop.agent.infrastructure.persistence.mapper.ConversationMapper;
import com.foursshop.agent.infrastructure.persistence.mapper.WorkflowTaskMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * Application service coordinating chat execution, task lifecycle and persistence.
 *
 * <p>PostgreSQL is the durable source of truth. Redis is only a bounded,
 * short-lived cache used to accelerate retrieval of recent conversation turns.</p>
 */
@Service
public class ChatApplicationService {

    private static final String DEMO_TENANT_CODE = "DEMO-4S";
    private static final String CHAT_TASK_TYPE = "CHAT";

    private final AgentOrchestrator orchestrator;
    private final Executor agentExecutor;
    private final ConversationMemoryService memory;
    private final ConversationMapper conversationMapper;
    private final WorkflowTaskMapper workflowTaskMapper;

    /**
     * Creates the chat application service and injects its collaborators.
     *
     * @param orchestrator LangGraph4j workflow entry point
     * @param agentExecutor executor used for asynchronous SSE processing
     * @param memory Redis-backed recent conversation cache
     * @param conversationMapper MyBatis mapper for durable conversation records
     * @param workflowTaskMapper MyBatis mapper for workflow task lifecycle records
     * @implNote Called by Spring dependency injection when the application starts.
     */
    public ChatApplicationService(
            AgentOrchestrator orchestrator,
            Executor agentExecutor,
            ConversationMemoryService memory,
            ConversationMapper conversationMapper,
            WorkflowTaskMapper workflowTaskMapper
    ) {
        this.orchestrator = orchestrator;
        this.agentExecutor = agentExecutor;
        this.memory = memory;
        this.conversationMapper = conversationMapper;
        this.workflowTaskMapper = workflowTaskMapper;
    }

    /**
     * Executes one chat turn and records its task and conversation lifecycle.
     *
     * @param request validated chat input from ChatController
     * @return response containing the persisted task UUID and generated answer
     * @throws IllegalStateException when durable persistence or workflow execution fails
     * @implNote Called by {@code ChatController.chat}. The method persists the user
     *           message, creates a RUNNING task, invokes the Agent graph, marks the
     *           task COMPLETED/FAILED, then persists the assistant response.
     */
    public ChatResponse chat(ChatRequest request) {
        persistMessage(request.sessionId(), "USER", request.message());
        appendCacheSafely(request.sessionId(), "USER", request.message());

        UUID tenantId = findDemoTenantId();
        UUID sessionId = toInternalSessionId(tenantId, request.sessionId());
        UUID taskId = createTask(tenantId, sessionId, request.message());

        try {
            // Invoke the LangGraph4j graph only after the incoming turn and task are durable.
            ChatResponse graphResponse = orchestrator.run(request);
            // Persist the assistant message before closing the task lifecycle.
            // If message persistence fails, the task remains RUNNING and can be marked FAILED.
            persistMessage(request.sessionId(), "ASSISTANT", graphResponse.answer());
            appendCacheSafely(request.sessionId(), "ASSISTANT", graphResponse.answer());

            completeTask(taskId, graphResponse.answer(), graphResponse.intent());

            // The persisted task UUID is the canonical task identifier returned to the UI.
            return new ChatResponse(
                    request.sessionId(),
                    taskId.toString(),
                    graphResponse.status(),
                    graphResponse.answer(),
                    graphResponse.intent(),
                    graphResponse.citations()
            );
        } catch (RuntimeException exception) {
            failTask(taskId, "AGENT_EXECUTION_FAILED");
            throw exception;
        }
    }

    /**
     * Starts an asynchronous Server-Sent Events response.
     *
     * @param request validated chat input from ChatController
     * @return SSE emitter that sends task, done or error events to the browser
     * @implNote Called by {@code ChatController.stream}. The current implementation
     *           streams task completion events; graph-node and token-level streaming
     *           will be connected in the workflow streaming stage.
     */
    public SseEmitter stream(ChatRequest request) {
        SseEmitter emitter = new SseEmitter(120_000L);

        agentExecutor.execute(() -> {
            try {
                ChatResponse result = chat(request);
                emitter.send(SseEmitter.event().name("task").data(result));
                emitter.send(SseEmitter.event().name("done").data("[DONE]"));
                emitter.complete();
            } catch (Exception exception) {
                // Do not expose SQL, model-provider or infrastructure details to the browser.
                try {
                    emitter.send(SseEmitter.event()
                            .name("error")
                            .data("The request could not be completed."));
                } catch (IOException ignored) {
                    // The browser may have disconnected before the error event was sent.
                }
                emitter.completeWithError(exception);
            }
        });

        return emitter;
    }

    /**
     * Creates a durable workflow task in RUNNING state.
     *
     * @param tenantId tenant that owns the task
     * @param sessionId internal PostgreSQL session UUID
     * @param message original user message
     * @return newly generated task UUID
     * @throws IllegalStateException when the task row cannot be inserted
     * @implNote Called by {@code chat} immediately before invoking the Agent graph.
     */
    private UUID createTask(UUID tenantId, UUID sessionId, String message) {
        UUID taskId = UUID.randomUUID();
        int rows = workflowTaskMapper.insertTask(
                taskId, tenantId, sessionId, CHAT_TASK_TYPE, message);
        if (rows != 1) {
            throw new IllegalStateException("Workflow task could not be created.");
        }
        return taskId;
    }

    /**
     * Changes a running task to COMPLETED and stores its result JSON.
     *
     * @param taskId workflow task UUID
     * @param answer final answer generated by the Agent graph
     * @param intent recognized business intent
     * @return no return value
     * @throws IllegalStateException when the task is not in RUNNING state
     * @implNote Called by {@code chat} after a successful Agent graph invocation.
     */
    private void completeTask(UUID taskId, String answer, String intent) {
        int rows = workflowTaskMapper.completeTask(taskId, answer, intent);
        if (rows != 1) {
            throw new IllegalStateException("Workflow task could not transition to COMPLETED.");
        }
    }

    /**
     * Changes a running task to FAILED using a non-sensitive error code.
     *
     * @param taskId workflow task UUID
     * @param errorCode stable internal error code
     * @return no return value
     * @implNote Called by {@code chat} when graph execution or result persistence fails.
     */
    private void failTask(UUID taskId, String errorCode) {
        workflowTaskMapper.failTask(taskId, errorCode);
    }

    /**
     * Resolves the demo tenant identifier used by the current unauthenticated prototype.
     *
     * @return active demo tenant UUID
     * @throws IllegalStateException when the demo tenant has not been initialized
     * @implNote Called by {@code chat} and {@code persistMessage}. In production this
     *           must be replaced with the tenant ID from the authenticated principal.
     */
    private UUID findDemoTenantId() {
        UUID tenantId = conversationMapper.findTenantIdByCode(DEMO_TENANT_CODE);
        if (tenantId == null) {
            throw new IllegalStateException(
                    "Required demo tenant is missing. Run database/init/001_schema.sql first.");
        }
        return tenantId;
    }

    /**
     * Converts an external session key to a stable UUID scoped to one tenant.
     *
     * @param tenantId tenant UUID
     * @param externalSessionId session key supplied by the React client
     * @return deterministic UUID suitable for PostgreSQL UUID columns
     * @implNote Called by {@code chat} and {@code persistMessage}; tenant scoping
     *           prevents the same external key from mapping to another tenant's session.
     */
    private UUID toInternalSessionId(UUID tenantId, String externalSessionId) {
        return UUID.nameUUIDFromBytes(
                (tenantId + ":" + externalSessionId).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Stores a conversation message in PostgreSQL under the demo tenant.
     *
     * @param externalSessionId client-provided session key, up to 100 characters
     * @param role USER or ASSISTANT
     * @param content message text to persist
     * @return no return value; successful completion means the row was inserted
     * @throws IllegalStateException when durable persistence fails
     * @implNote Called by {@code chat} for both the incoming user message and
     *           generated assistant response.
     */
    private void persistMessage(String externalSessionId, String role, String content) {
        try {
            UUID tenantId = findDemoTenantId();
            UUID sessionId = toInternalSessionId(tenantId, externalSessionId);

            // Ensure the parent session exists before inserting the message row.
            int sessionRows = conversationMapper.upsertSession(sessionId, tenantId);
            if (sessionRows != 1) {
                throw new IllegalStateException("Conversation session could not be created.");
            }

            int messageRows = conversationMapper.insertMessage(sessionId, role, content);
            if (messageRows != 1) {
                throw new IllegalStateException("Conversation message could not be persisted.");
            }
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Failed to persist conversation message.", exception);
        }
    }

    /**
     * Updates the Redis recent-message cache without making the cache mandatory.
     *
     * @param sessionId external client session key
     * @param role USER or ASSISTANT
     * @param content message text
     * @return no return value
     * @implNote Called by {@code chat} after PostgreSQL persistence. Redis failures
     *           are intentionally ignored because PostgreSQL already owns the durable copy.
     */
    private void appendCacheSafely(String sessionId, String role, String content) {
        try {
            memory.append(sessionId, role, content);
        } catch (RuntimeException ignored) {
            // Redis is an optimization; a cache outage must not discard a persisted chat turn.
        }
    }
}
