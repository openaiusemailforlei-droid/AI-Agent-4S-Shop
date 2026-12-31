package com.foursshop.agent.application;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Request-thread citation collector used by RAG tools and the Agent response.
 *
 * <p>Spring AI tool calls are executed during the current chat invocation.
 * This request-local context lets a knowledge tool attach source references
 * without changing the public Spring AI tool schema or storing callbacks in
 * serializable LangGraph state.</p>
 */
public final class KnowledgeCitationContext {

    private static final ThreadLocal<Set<String>> CITATIONS =
            ThreadLocal.withInitial(LinkedHashSet::new);

    private KnowledgeCitationContext() {
        // Utility class; citation state is isolated per request thread.
    }

    /**
     * Adds one source reference to the current request.
     *
     * @param citation human-readable source citation including version and document ID
     * @return no return value
     * @implNote Called by KnowledgeRetrievalService for every approved RAG hit.
     */
    public static void record(String citation) {
        if (citation != null && !citation.isBlank()) {
            CITATIONS.get().add(citation);
        }
    }

    /**
     * Returns all unique citations and clears the current request context.
     *
     * @return immutable source citation list in first-seen order
     * @implNote Called by AgentOrchestrator.run when constructing ChatResponse.
     */
    public static List<String> consume() {
        List<String> citations = new ArrayList<>(CITATIONS.get());
        CITATIONS.remove();
        return List.copyOf(citations);
    }

    /**
     * Clears citations when graph execution fails or a request is restarted.
     *
     * @return no return value
     * @implNote Called by AgentOrchestrator.run before graph invocation and
     *           from its exception path to prevent cross-request leakage.
     */
    public static void clear() {
        CITATIONS.remove();
    }
}
