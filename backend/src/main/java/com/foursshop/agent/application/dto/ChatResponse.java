package com.foursshop.agent.application.dto;
import java.util.List;
/** Stable response contract for the React client. */
public record ChatResponse(String sessionId, String taskId, String status, String answer, String intent, List<String> citations) {}