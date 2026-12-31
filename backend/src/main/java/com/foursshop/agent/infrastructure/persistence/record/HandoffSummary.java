package com.foursshop.agent.infrastructure.persistence.record;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Minimal human handoff inbox projection.
 *
 * @param handoffId handoff UUID
 * @param taskId related workflow task UUID
 * @param requesterName display name of the requester
 * @param reason stable handoff reason code
 * @param status current handoff status
 * @param createdAt creation timestamp
 */
public record HandoffSummary(
        UUID handoffId,
        UUID taskId,
        String requesterName,
        String reason,
        String status,
        OffsetDateTime createdAt
) {
}
