package com.foursshop.agent.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Login request contract.
 *
 * @param tenantCode tenant business code
 * @param username login name
 * @param password raw password; sent only over HTTPS outside local development
 */
public record LoginRequest(
        @NotBlank @Size(max = 50) String tenantCode,
        @NotBlank @Size(max = 80) String username,
        @NotBlank @Size(max = 200) String password
) {
}
