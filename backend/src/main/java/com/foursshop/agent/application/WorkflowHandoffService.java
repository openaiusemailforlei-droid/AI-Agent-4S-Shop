package com.foursshop.agent.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foursshop.agent.application.dto.HandoffRequest;
import com.foursshop.agent.infrastructure.persistence.mapper.WorkflowHandoffMapper;
import com.foursshop.agent.infrastructure.persistence.record.HandoffSummary;
import com.foursshop.agent.security.AuthenticatedUser;
import com.foursshop.agent.security.AuthenticatedUserContext;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Application use cases for requesting and viewing human handoffs.
 *
 * <p>This service deliberately does not resume Agent execution. Staff resolution
 * and safe workflow resumption are separate operations that require validated
 * business preconditions and a durable checkpoint.</p>
 */
@Service
public class WorkflowHandoffService {

    private static final Set<String> ALLOWED_REASONS = Set.of(
            "USER_REQUEST",
            "LOW_CONFIDENCE",
            "POLICY_RESTRICTION",
            "TOOL_FAILURE",
            "BUSINESS_EXCEPTION"
    );

    private static final Set<String> STAFF_ROLES = Set.of(
            "SALES_ADVISOR",
            "SERVICE_ADVISOR",
            "TECHNICIAN",
            "PARTS_SPECIALIST",
            "STORE_MANAGER",
            "GROUP_ADMIN"
    );

    private final WorkflowHandoffMapper handoffMapper;
    private final AuthenticatedUserContext userContext;
    private final ObjectMapper objectMapper;

    /**
     * Creates the handoff use-case service.
     *
     * @param handoffMapper tenant-scoped MyBatis persistence contract
     * @param userContext verified JWT principal accessor
     * @param objectMapper JSON serializer for minimized handoff context
     * @implNote Called by Spring dependency injection during application startup.
     */
    public WorkflowHandoffService(
            WorkflowHandoffMapper handoffMapper,
            AuthenticatedUserContext userContext,
            ObjectMapper objectMapper
    ) {
        this.handoffMapper = handoffMapper;
        this.userContext = userContext;
        this.objectMapper = objectMapper;
    }

    /**
     * Moves a currently running user-owned task to the human assistance queue.
     *
     * @param taskId task UUID from the URL
     * @param request validated reason code
     * @return newly created handoff UUID
     * @throws AccessDeniedException if the task is not owned by the current user
     * @throws IllegalArgumentException if the reason code is not allow-listed
     * @throws IllegalStateException if the task is no longer eligible for handoff
     * @implNote Called by TaskController.requestHandoff. Task transition and handoff
     *           insert run in one PostgreSQL transaction; a duplicate active handoff
     *           is rejected by the database's partial unique index.
     */
    @Transactional
    public UUID requestHandoff(UUID taskId, HandoffRequest request) {
        AuthenticatedUser user = userContext.requireUser();
        if (!ALLOWED_REASONS.contains(request.reason())) {
            throw new IllegalArgumentException("Unsupported handoff reason.");
        }

        int owned = handoffMapper.countOwnedTask(taskId, user.tenantId(), user.userId());
        if (owned != 1) {
            // Do not reveal whether another user's task exists.
            throw new AccessDeniedException("The task is not available to the current user.");
        }

        int changed = handoffMapper.moveTaskToWaitingHuman(taskId, user.tenantId());
        if (changed != 1) {
            throw new IllegalStateException("Only a running task can be handed off.");
        }

        UUID handoffId = UUID.randomUUID();
        String contextJson = serializeContext(Map.of(
                "taskId", taskId.toString(),
                "requestedBy", user.userId().toString(),
                "reason", request.reason()
        ));
        int inserted = handoffMapper.insertHandoff(
                handoffId, taskId, user.tenantId(), user.userId(),
                request.reason(), contextJson);
        if (inserted != 1) {
            throw new IllegalStateException("Human handoff could not be created.");
        }
        return handoffId;
    }

    /**
     * Returns the current tenant's open handoffs to authorized dealership staff.
     *
     * @return up to 100 oldest-first open handoff summaries
     * @throws AccessDeniedException if the current user is not dealership staff
     * @implNote Called by TaskController.handoffInbox. Tenant scope is always taken
     *           from the verified principal and never from a query parameter.
     */
    @Transactional(readOnly = true)
    public List<HandoffSummary> listOpenHandoffs() {
        AuthenticatedUser user = userContext.requireUser();
        boolean staff = user.roles().stream().anyMatch(STAFF_ROLES::contains);
        if (!staff) {
            throw new AccessDeniedException("Dealership staff role is required.");
        }
        return handoffMapper.findOpenHandoffs(user.tenantId());
    }

    /**
     * Serializes only allow-listed, non-sensitive handoff metadata.
     *
     * @param context minimal metadata map
     * @return JSON representation stored in PostgreSQL
     * @throws IllegalStateException if serialization unexpectedly fails
     * @implNote Called by requestHandoff before inserting the handoff row.
     */
    private String serializeContext(Map<String, String> context) {
        try {
            return objectMapper.writeValueAsString(context);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Handoff context could not be serialized.", exception);
        }
    }
}
