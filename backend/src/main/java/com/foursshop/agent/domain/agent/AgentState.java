package com.foursshop.agent.domain.agent;

import java.util.List;
import java.util.Map;

/**
 * Typed state shared by all LangGraph4j nodes in the dealership Agent graph.
 */
public class AgentState extends org.bsc.langgraph4j.state.AgentState {

    public static final String USER_MESSAGE = "userMessage";
    public static final String INTENT = "intent";
    public static final String ANSWER = "answer";
    public static final String SESSION_ID = "sessionId";
    public static final String SUMMARY = "summary";
    public static final String HISTORY = "history";
    public static final String SKILL_ID = "skillId";
    public static final String SKILL_DESCRIPTION = "skillDescription";
    public static final String REQUIRED_FIELDS = "requiredFields";
    public static final String MISSING_FIELDS = "missingFields";
    public static final String NEEDS_USER_INPUT = "needsUserInput";
    public static final String AUTHORIZATION_STATUS = "authorizationStatus";
    public static final String RESULT_VALIDATION = "resultValidation";
    public static final String TASK_STATUS = "taskStatus";
    public static final String PROGRESS_LISTENER = "progressListener";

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

    /**
     * Reads a state value as a string list without unchecked casts at call sites.
     *
     * @param key state key constant
     * @return immutable string list, or an empty list when absent
     * @implNote Called by the ask_user graph node for missing-field clarification.
     */
    /**
     * Publishes a workflow stage update to the caller when a listener is present.
     *
     * @param stage stable workflow stage identifier
     * @param message user-readable progress message
     * @return no return value
     * @implNote Called by LangGraph4j nodes. The listener is request-scoped and
     *           is supplied as initial graph state by AgentOrchestrator.run.
     */
    public void notifyProgress(String stage, String message) {
        Object listener = value(PROGRESS_LISTENER).orElse(null);
        if (listener instanceof AgentProgressListener progressListener) {
            progressListener.onProgress(stage, message);
        }
    }

    /**
     * Reads a state value as a string list without unchecked casts at call sites.
     *
     * @param key state key constant
     * @return immutable string list, or an empty list when absent
     * @implNote Called by the ask_user graph node for missing-field clarification.
     */
    public List<String> stringList(String key) {
        Object raw = value(key).orElse(List.of());
        if (!(raw instanceof List<?> values)) {
            return List.of();
        }
        return values.stream().map(Object::toString).toList();
    }
}
