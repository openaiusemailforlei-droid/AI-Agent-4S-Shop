package com.foursshop.agent.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * User-provided reason for requesting human assistance.
 *
 * @param reason short stable reason code; free-form text is deliberately not accepted
 */
public record HandoffRequest(
        @NotBlank
        @Size(max = 60)
        String reason
) {
}
