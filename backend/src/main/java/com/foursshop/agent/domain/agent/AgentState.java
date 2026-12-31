package com.foursshop.agent.domain.agent;

import java.util.Map;

/**
 * Typed state shared by all LangGraph4j nodes in the dealership Agent graph.
 *
 * <p>State keys are constants to avoid accidental spelling differences between
 * node implementations.</p>
 */
public class AgentState extends org.bsc.langgraph4j.state.AgentState {

    public static final String USER_MESSAGE = "userMessage";
    public static final String INTENT = "intent";
    public static final String ANSWER = "answer";
    public static final String SESSION_ID = "sessionId";
    public static final String SUMMARY = "summary";
    public static final String HISTORY = "history";

    /**
     * Creates the graph state from the initial node input map.
     *
     * @param initData initial state values supplied by AgentOrchestrator.run
     * @implNote Called by LangGraph4j when a graph invocation starts.
     */
    public AgentState(Map<String, Object> initData) {
        super(initData);
    }

    /**
     * Reads one state value as text, returning an empty string when absent.
     *
     * @param key state key constant
     * @return state value converted to text, or an empty string
     * @implNote Called by LangGraph4j node implementations and answer composition.
     */
    public String text(String key) {
        return String.valueOf(value(key).orElse(""));
    }
}
