package com.foursshop.agent.infrastructure.persistence.mapper;

import com.foursshop.agent.infrastructure.persistence.record.HandoffSummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.UUID;

/**
 * Persistence contract for human handoff requests.
 *
 * <p>All operations include tenant ownership. SQL is maintained in the matching
 * MyBatis XML file so application services cannot bypass the ownership predicates.</p>
 */
@Mapper
public interface WorkflowHandoffMapper {

    /**
     * Checks that the task belongs to the authenticated user and tenant.
     *
     * @param taskId task UUID supplied in the URL
     * @param tenantId tenant from the verified JWT principal
     * @param userId user from the verified JWT principal
     * @return number of matching tasks; zero means not visible to this user
     * @implNote Called by WorkflowHandoffService before a customer or staff member
     *           can request handoff for a task.
     */
    int countOwnedTask(
            @Param("taskId") UUID taskId,
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId
    );

    /**
     * Atomically changes an eligible task to WAITING_HUMAN.
     *
     * @param taskId task UUID
     * @param tenantId authenticated tenant UUID
     * @return affected row count; exactly one means the transition succeeded
     * @implNote Called inside the same transaction as insertHandoff.
     */
    int moveTaskToWaitingHuman(
            @Param("taskId") UUID taskId,
            @Param("tenantId") UUID tenantId
    );

    /**
     * Creates an idempotent handoff request.
     *
     * @param handoffId new handoff UUID
     * @param taskId task UUID
     * @param tenantId authenticated tenant UUID
     * @param requestedBy authenticated requester UUID
     * @param reason stable handoff reason code
     * @param contextJson minimized JSON context for staff
     * @return inserted row count
     * @implNote Called by WorkflowHandoffService in a transaction with task status update.
     */
    int insertHandoff(
            @Param("handoffId") UUID handoffId,
            @Param("taskId") UUID taskId,
            @Param("tenantId") UUID tenantId,
            @Param("requestedBy") UUID requestedBy,
            @Param("reason") String reason,
            @Param("contextJson") String contextJson
    );

    /**
     * Lists the tenant's open handoffs for authorized staff.
     *
     * @param tenantId tenant from verified JWT
     * @return newest-first handoff inbox
     * @implNote Called by WorkflowHandoffService after requiring a staff role.
     */
    List<HandoffSummary> findOpenHandoffs(@Param("tenantId") UUID tenantId);
}
