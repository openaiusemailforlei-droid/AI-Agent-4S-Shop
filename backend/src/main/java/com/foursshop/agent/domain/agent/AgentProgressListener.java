package com.foursshop.agent.domain.agent;

/**
 * Request-scoped callback for reporting Agent workflow progress.
 */
@FunctionalInterface
public interface AgentProgressListener {

    AgentProgressListener NO_OP = (stage, message) -> { };

    /**
     * Receives one workflow stage update.
     *
     * @param stage stable stage identifier
     * @param message user-readable progress text
     * @implNote Invoked by AgentState.notifyProgress from LangGraph4j node execution.
     */
    void onProgress(String stage, String message);
}
