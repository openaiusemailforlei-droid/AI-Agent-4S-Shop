package com.foursshop.agent.infrastructure.persistence.mapper;

import com.foursshop.agent.infrastructure.persistence.record.WorkflowTaskSummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.UUID;

/**
 * Tenant- and user-scoped read-only access to workflow task history.
 *
 * <p>Task ownership is derived through the conversation session, not from
 * request parameters supplied by the browser.</p>
 */
@Mapper
public interface WorkflowTaskQueryMapper {

    /**
     * Lists recent tasks owned by one authenticated tenant user.
     *
     * @param tenantId verified tenant UUID
     * @param userId verified user UUID
     * @param limit maximum number of rows
     * @return task summaries ordered newest first
     * @implNote Called by WorkflowTaskQueryService.listRecentTasks.
     */
    List<WorkflowTaskSummary> findRecentTasks(
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId,
            @Param("limit") int limit
    );
}
