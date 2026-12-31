package com.foursshop.agent.domain.agent;
import java.util.Map;
/** Shared typed state for LangGraph4j workflow nodes. */
public class AgentState extends org.bsc.langgraph4j.state.AgentState {
 public static final String USER_MESSAGE="userMessage", INTENT="intent", ANSWER="answer", SESSION_ID="sessionId";
 public AgentState(Map<String,Object> initData) { super(initData); }
 public String text(String key) { return String.valueOf(value(key).orElse("")); }
}