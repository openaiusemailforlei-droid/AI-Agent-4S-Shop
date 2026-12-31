package com.foursshop.agent.infrastructure.persistence.record;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Read-only task history projection returned to the current authenticated user.
 *
 * @param taskId workflow task UUID
 * @param taskType task category such as CHAT
 * @param status lifecycle status
 * @param message original user request
 * @param answer persisted Agent response, when available
 * @param errorMessage safe application error code, when failed
 * @param createdAt task creation timestamp
 * @param updatedAt last task state update timestamp
 */
public record WorkflowTaskSummary(
        UUID taskId,
        String taskType,
        String status,
        String message,
        String answer,
        String errorMessage,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
