package com.foursshop.agent.domain.agent;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Request-scoped bridge between LangGraph4j state and external progress listeners.
 *
 * <p>LangGraph4j serializes/clones graph state between nodes. Therefore a lambda,
 * callback or Spring object must never be stored in AgentState. The graph state
 * stores only a serializable listener ID; the actual callback remains here and is
 * removed in AgentOrchestrator.run's finally block.</p>
 */
public final class AgentProgressListenerRegistry {

    private static final ConcurrentMap<String, AgentProgressListener> LISTENERS =
            new ConcurrentHashMap<>();

    private AgentProgressListenerRegistry() {
        // Utility class; all methods are static.
    }

    /**
     * Registers the callback for one graph invocation.
     *
     * @param listenerId unique invocation identifier stored in AgentState
     * @param listener request-scoped callback to receive progress events
     * @return no return value
     * @implNote Called by AgentOrchestrator.run before invoking the compiled graph.
     */
    public static void register(String listenerId, AgentProgressListener listener) {
        LISTENERS.put(listenerId, listener);
    }

    /**
     * Publishes a progress event to the callback registered for this invocation.
     *
     * @param listenerId invocation identifier carried by the serializable graph state
     * @param stage stable workflow stage identifier
     * @param message user-readable progress message
     * @return no return value
     * @implNote Called by AgentState.notifyProgress from LangGraph4j graph nodes.
     *           Missing registrations are ignored because NO_OP is a valid state.
     */
    public static void publish(String listenerId, String stage, String message) {
        AgentProgressListener listener = LISTENERS.get(listenerId);
        if (listener != null) {
            listener.onProgress(stage, message);
        }
    }

    /**
     * Removes the callback after the graph invocation completes or fails.
     *
     * @param listenerId invocation identifier to remove
     * @return no return value
     * @implNote Called from the finally block of AgentOrchestrator.run to prevent
     *           callback retention and cross-request progress leakage.
     */
    public static void remove(String listenerId) {
        LISTENERS.remove(listenerId);
    }
}
