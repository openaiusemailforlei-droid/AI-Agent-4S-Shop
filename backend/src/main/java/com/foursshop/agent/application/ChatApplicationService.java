package com.foursshop.agent.application;

import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import com.foursshop.agent.domain.agent.AgentOrchestrator;
import com.foursshop.agent.infrastructure.memory.ConversationMemoryService;
import com.foursshop.agent.infrastructure.persistence.mapper.ConversationMapper;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * Application service coordinating chat execution and conversation persistence.
 *
 * <p>PostgreSQL is the durable source of truth. Redis is only a bounded,
 * short-lived cache used to accelerate retrieval of recent conversation turns.</p>
 */
@Service
public class ChatApplicationService {

    private static final String DEMO_TENANT_CODE = "DEMO-4S";

    private final AgentOrchestrator orchestrator;
    private final Executor agentExecutor;
    private final ConversationMemoryService memory;
    private final ConversationMapper conversationMapper;

    /**
     * Creates the chat application service and injects its collaborators.
     *
     * @param orchestrator LangGraph4j workflow entry point
     * @param agentExecutor executor used for asynchronous SSE processing
     * @param memory Redis-backed recent conversation cache
     * @param conversationMapper MyBatis mapper for durable PostgreSQL records
     * @implNote Called by Spring dependency injection when the application starts.
     */
    public ChatApplicationService(
            AgentOrchestrator orchestrator,
            Executor agentExecutor,
            ConversationMemoryService memory,
            ConversationMapper conversationMapper
    ) {
        this.orchestrator = orchestrator;
        this.agentExecutor = agentExecutor;
        this.memory = memory;
        this.conversationMapper = conversationMapper;
    }

    /**
     * Executes one chat turn and persists both sides of the conversation.
     *
     * @param request validated chat input from ChatController
     * @return agent response containing session, task, status, answer and intent
     * @throws IllegalStateException when durable conversation persistence fails
     * @implNote Called by {@code ChatController.chat}. The method persists the
     *           user message, invokes the Agent graph, then persists the answer.
     */
    public ChatResponse chat(ChatRequest request) {
        persistMessage(request.sessionId(), "USER", request.message());
        appendCacheSafely(request.sessionId(), "USER", request.message());

        // Invoke the LangGraph4j graph only after the incoming user turn is durable.
        ChatResponse response = orchestrator.run(request);

        // Persist the assistant response before returning it to the HTTP caller.
        persistMessage(request.sessionId(), "ASSISTANT", response.answer());
        appendCacheSafely(request.sessionId(), "ASSISTANT", response.answer());
        return response;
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
     * Stores a conversation message in PostgreSQL under the demo tenant.
     *
     * @param externalSessionId client-provided session key, up to 100 characters
     * @param role USER or ASSISTANT
     * @param content message text to persist
     * @return no return value; successful completion means the row was inserted
     * @throws IllegalStateException when the demo tenant is missing or persistence fails
     * @implNote Called by {@code chat} for the incoming user message and generated
     *           assistant response. A deterministic UUID maps the external session
     *           key to the PostgreSQL UUID primary key.
     */
    private void persistMessage(String externalSessionId, String role, String content) {
        try {
            UUID tenantId = conversationMapper.findTenantIdByCode(DEMO_TENANT_CODE);
            if (tenantId == null) {
                throw new IllegalStateException(
                        "Required demo tenant is missing. Run database/init/001_schema.sql first.");
            }

            UUID sessionId = UUID.nameUUIDFromBytes(
                    (tenantId + ":" + externalSessionId).getBytes(StandardCharsets.UTF_8));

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
