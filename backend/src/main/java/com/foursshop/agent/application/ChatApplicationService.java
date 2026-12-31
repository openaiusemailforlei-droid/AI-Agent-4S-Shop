package com.foursshop.agent.application;

import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import com.foursshop.agent.domain.agent.AgentOrchestrator;
import com.foursshop.agent.domain.agent.AgentProgressListener;
import com.foursshop.agent.infrastructure.memory.ConversationMemoryService;
import com.foursshop.agent.infrastructure.persistence.mapper.ConversationMapper;
import com.foursshop.agent.infrastructure.persistence.mapper.WorkflowTaskMapper;
import com.foursshop.agent.infrastructure.persistence.record.ConversationMessageRow;
import com.foursshop.agent.security.AuthenticatedUser;
import com.foursshop.agent.security.AuthenticatedUserContext;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Application service coordinating chat execution, task lifecycle and persistence.
 *
 * <p>PostgreSQL is the durable source of truth. Redis is only a bounded,
 * short-lived cache used to accelerate retrieval of recent conversation turns.</p>
 */
@Service
public class ChatApplicationService {

    private static final String CHAT_TASK_TYPE = "CHAT";

    private final AgentOrchestrator orchestrator;
    private final AsyncTaskExecutor agentExecutor;
    private final ConversationMemoryService memory;
    private final ConversationMapper conversationMapper;
    private final WorkflowTaskMapper workflowTaskMapper;
    private final AuthenticatedUserContext userContext;
    private final ConversationSummaryService summaryService;

    /**
     * Creates the chat application service and injects its collaborators.
     *
     * @param orchestrator LangGraph4j workflow entry point
     * @param agentExecutor executor used for asynchronous SSE processing
     * @param memory Redis-backed recent conversation cache
     * @param conversationMapper MyBatis mapper for durable conversation records
     * @param workflowTaskMapper MyBatis mapper for workflow task lifecycle records
     * @param userContext verified tenant and user identity
     * @implNote Called by Spring dependency injection when the application starts.
     */
    public ChatApplicationService(
            AgentOrchestrator orchestrator,
            AsyncTaskExecutor agentExecutor,
            ConversationMemoryService memory,
            ConversationMapper conversationMapper,
            WorkflowTaskMapper workflowTaskMapper,
            AuthenticatedUserContext userContext,
            ConversationSummaryService summaryService
    ) {
        this.orchestrator = orchestrator;
        this.agentExecutor = agentExecutor;
        this.memory = memory;
        this.conversationMapper = conversationMapper;
        this.workflowTaskMapper = workflowTaskMapper;
        this.userContext = userContext;
        this.summaryService = summaryService;
    }

    /**
     * Executes one chat turn and records its task and conversation lifecycle.
     *
     * @param request validated chat input from ChatController
     * @return response containing the persisted task UUID and generated answer
     * @throws IllegalStateException when durable persistence or workflow execution fails
     * @implNote Called by ChatController.chat. Tenant and user IDs are obtained from
     *           the verified JWT principal, never from request JSON or LLM output.
     */
    public ChatResponse chat(ChatRequest request) {
        return chat(request, AgentProgressListener.NO_OP);
    }

    /**
     * Executes a chat turn while publishing LangGraph node progress to an optional listener.
     *
     * @param request validated chat input
     * @param progressListener request-scoped workflow progress callback
     * @return persisted task and assistant response
     * @implNote Called by the synchronous chat method with a no-op listener or by
     *           stream with an SSE-backed listener.
     */
    private ChatResponse chat(ChatRequest request, AgentProgressListener progressListener) {
        AuthenticatedUser user = userContext.requireUser();
        UUID sessionId = toInternalSessionId(user, request.sessionId());

        // Load the previous context before adding the current user turn.
        String summary = conversationMapper.findSessionSummary(sessionId);
        String recentHistory = buildRecentHistory(sessionId);

        persistMessage(sessionId, user, "USER", request.message());
        appendCacheSafely(sessionId.toString(), "USER", request.message());

        UUID taskId = createTask(user.tenantId(), sessionId, request.message());
        try {
            // Persist graph node starts before forwarding progress to the browser.
            AgentProgressListener durableProgressListener = (stage, message) -> {
                recordTaskStep(taskId, stage);
                progressListener.onProgress(stage, message);
            };

            // Invoke the LangGraph4j graph only after the incoming turn and task are durable.
            ChatResponse graphResponse = orchestrator.run(
                    request, summary, recentHistory, durableProgressListener);

            // Persist the assistant message before closing the task lifecycle.
            persistMessage(sessionId, user, "ASSISTANT", graphResponse.answer());
            appendCacheSafely(sessionId.toString(), "ASSISTANT", graphResponse.answer());
            completeTask(taskId, graphResponse);
            workflowTaskMapper.completeRunningTaskSteps(taskId);
            refreshSummaryWhenRequired(sessionId);

            return new ChatResponse(
                    request.sessionId(),
                    taskId.toString(),
                    graphResponse.status(),
                    graphResponse.answer(),
                    graphResponse.intent(),
                    graphResponse.citations()
            );
        } catch (RuntimeException exception) {
            workflowTaskMapper.failRunningTaskSteps(taskId);
            failTask(taskId, "AGENT_EXECUTION_FAILED");
            throw exception;
        }
    }

    /**
     * Starts an asynchronous Server-Sent Events response.
     *
     * @param request validated chat input from ChatController
     * @return SSE emitter that sends task, done or error events to the browser
     * @implNote Called by ChatController.stream. AsyncConfig propagates the caller's
     *           authenticated SecurityContext to the worker thread.
     */
    public SseEmitter stream(ChatRequest request) {
        SseEmitter emitter = new SseEmitter(120_000L);
        agentExecutor.execute(() -> {
            try {
                ChatResponse result = chat(request, (stage, message) -> {
                    try {
                        emitter.send(SseEmitter.event().name("progress")
                                .data(java.util.Map.of("stage", stage, "message", message)));
                    } catch (IOException ignored) {
                        // Client disconnect does not cancel an already accepted business task.
                    }
                });
                emitter.send(SseEmitter.event().name("task").data(result));
                emitter.send(SseEmitter.event().name("done").data("[DONE]"));
                emitter.complete();
            } catch (Exception exception) {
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
     * @implNote Called by chat immediately before invoking the Agent graph.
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
     * Persists the start of a graph node using a stable step sequence.
     *
     * @param taskId owning workflow task UUID
     * @param stage graph node identifier emitted by AgentState
     * @return no return value
     * @throws IllegalStateException when the step cannot be recorded
     * @implNote Called by the durable progress listener before the SSE event is sent.
     */
    private void recordTaskStep(UUID taskId, String stage) {
        int stepNo = switch (stage) {
            case "INTENT_RECOGNITION" -> 10;
            case "PARAMETER_VALIDATION" -> 20;
            case "ASK_USER" -> 30;
            case "AUTHORIZATION" -> 40;
            case "WORKFLOW_EXECUTION" -> 50;
            case "RESULT_VALIDATION" -> 60;
            default -> throw new IllegalArgumentException("Unknown Agent stage: " + stage);
        };

        int rows = workflowTaskMapper.startTaskStep(taskId, stepNo, stage);
        if (rows != 1) {
            throw new IllegalStateException("Workflow task step could not be recorded.");
        }
    }

    /**
     * Changes a running task to COMPLETED and stores its result JSON.
     *
     * @param taskId workflow task UUID
     * @param response validated response generated by the Agent graph
     * @return no return value
     * @throws IllegalStateException when the task is not in RUNNING state
     * @implNote Called by chat after the answer message is durable.
     */
    private void completeTask(UUID taskId, ChatResponse response) {
        int rows;
        if ("WAITING_USER_INPUT".equals(response.status())) {
            rows = workflowTaskMapper.waitForUserInput(taskId, response.answer());
        } else {
            rows = workflowTaskMapper.completeTask(
                    taskId, response.answer(), response.intent());
        }
        if (rows != 1) {
            throw new IllegalStateException("Workflow task status could not be updated.");
        }
    }

    /**
     * Changes a running task to FAILED using a non-sensitive error code.
     *
     * @param taskId workflow task UUID
     * @param errorCode stable internal error code
     * @return no return value
     * @implNote Called by chat when graph execution or response persistence fails.
     */
    private void failTask(UUID taskId, String errorCode) {
        workflowTaskMapper.failTask(taskId, errorCode);
    }

    /**
     * Creates a stable session UUID scoped to the authenticated tenant and user.
     *
     * @param user verified authenticated principal
     * @param externalSessionId session key supplied by the React client
     * @return deterministic UUID suitable for PostgreSQL UUID columns
     * @implNote Called by chat before persisting the user message.
     */
    private UUID toInternalSessionId(AuthenticatedUser user, String externalSessionId) {
        String scope = user.tenantId() + ":" + user.userId() + ":" + externalSessionId;
        return UUID.nameUUIDFromBytes(scope.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Persists a message under the authenticated user and tenant.
     *
     * @param sessionId internal PostgreSQL session UUID
     * @param user verified authenticated principal
     * @param role USER or ASSISTANT
     * @param content message text
     * @return no return value
     * @throws IllegalStateException when durable persistence fails
     * @implNote Called by chat for both the incoming user message and final answer.
     */
    private void persistMessage(
            UUID sessionId,
            AuthenticatedUser user,
            String role,
            String content
    ) {
        int sessionRows = conversationMapper.upsertSession(
                sessionId, user.tenantId(), user.userId());
        if (sessionRows != 1) {
            throw new IllegalStateException("Conversation session could not be created.");
        }

        int messageRows = conversationMapper.insertMessage(sessionId, role, content);
        if (messageRows != 1) {
            throw new IllegalStateException("Conversation message could not be persisted.");
        }
    }

    /**
     * Builds a bounded chronological context from Redis or durable PostgreSQL history.
     *
     * @param sessionId authenticated session UUID
     * @return compact role-labelled conversation context, bounded to 6,000 characters
     * @implNote Called by chat before invoking AgentOrchestrator. Redis is preferred;
     *           PostgreSQL is used after cache expiry, restart or cache loss.
     */
    private String buildRecentHistory(UUID sessionId) {
        java.util.List<String> recent = memory.recent(sessionId.toString());
        if (recent.isEmpty()) {
            recent = conversationMapper.findRecentMessages(sessionId, 20).stream()
                    .map(message -> message.role() + "|" + message.content())
                    .toList();
        }

        StringBuilder context = new StringBuilder();
        int start = Math.max(0, recent.size() - 10);
        for (int index = start; index < recent.size(); index++) {
            String message = recent.get(index);
            int separator = message.indexOf('|');
            if (separator <= 0) {
                continue;
            }
            String role = message.substring(0, separator);
            String content = message.substring(separator + 1);
            if (content.length() > 1000) {
                content = content.substring(0, 1000) + "…";
            }
            String line = role + ": " + content + "\\n";
            if (context.length() + line.length() > 6000) {
                break;
            }
            context.append(line);
        }
        return context.toString();
    }

    /**
     * Refreshes the long-term summary at fixed message-count intervals.
     *
     * @param sessionId authenticated session UUID
     * @return no return value
     * @implNote Called by chat after a completed assistant turn. Summary refresh
     *           is scheduled every 10 messages after the first 20 messages.
     */
    private void refreshSummaryWhenRequired(UUID sessionId) {
        int messageCount = conversationMapper.countMessages(sessionId);
        if (messageCount < 20 || messageCount % 10 != 0) {
            return;
        }

        String existingSummary = conversationMapper.findSessionSummary(sessionId);
        String recentHistory = buildRecentHistory(sessionId);
        String refreshed = summaryService.refresh(existingSummary, recentHistory);
        if (refreshed != null && !refreshed.isBlank()) {
            conversationMapper.updateSessionSummary(sessionId, refreshed);
        }
    }

    /**
     * Updates the Redis recent-message cache without making the cache mandatory.
     *
     * @param sessionId tenant/user-scoped internal session key
     * @param role USER or ASSISTANT
     * @param content message text
     * @return no return value
     * @implNote Called by chat after PostgreSQL persistence. Redis failures are
     *           intentionally ignored because PostgreSQL owns the durable copy.
     */
    private void appendCacheSafely(String sessionId, String role, String content) {
        try {
            memory.append(sessionId, role, content);
        } catch (RuntimeException ignored) {
            // Redis is an optimization; a cache outage must not discard a persisted chat turn.
        }
    }
}
