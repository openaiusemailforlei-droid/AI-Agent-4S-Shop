package com.foursshop.agent.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Chat input contract. Identity and authorization fields are intentionally absent:
 * they are obtained from the verified JWT principal, not from client JSON.
 *
 * @param sessionId client-generated session key, scoped by tenant and user on the server
 * @param message user message text
 */
public record ChatRequest(
        @NotBlank @Size(max = 100) String sessionId,
        @NotBlank @Size(max = 4000) String message
) {
}
