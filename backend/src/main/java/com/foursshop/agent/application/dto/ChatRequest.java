package com.foursshop.agent.application.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
/** Input contract. Identity fields will be sourced from the authenticated principal after IAM is enabled. */
public record ChatRequest(@NotBlank @Size(max=100) String sessionId, @NotBlank @Size(max=4000) String message, String tenantId, String userId, String role) {}