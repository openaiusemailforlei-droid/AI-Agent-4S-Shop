package com.foursshop.agent.application.dto;

import java.util.List;

/**
 * Stable response contract for the React client.
 *
 * @param sessionId client-facing conversation session key
 * @param taskId persisted workflow task UUID
 * @param status workflow status
 * @param answer assistant response
 * @param intent recognized business domain/intent
 * @param citations source references supporting the answer
 */
public record ChatResponse(
        String sessionId,
        String taskId,
        String status,
        String answer,
        String intent,
        List<String> citations
) {
}
