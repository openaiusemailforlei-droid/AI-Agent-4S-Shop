package com.foursshop.agent.application;

import com.foursshop.agent.infrastructure.persistence.mapper.WorkflowTaskQueryMapper;
import com.foursshop.agent.infrastructure.persistence.record.WorkflowTaskSummary;
import com.foursshop.agent.security.AuthenticatedUser;
import com.foursshop.agent.security.AuthenticatedUserContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Application use case for reading the current user's recent Agent tasks.
 */
@Service
@Transactional(readOnly = true)
public class WorkflowTaskQueryService {

    private static final int DEFAULT_LIMIT = 30;
    private static final int MAX_LIMIT = 100;

    private final WorkflowTaskQueryMapper taskMapper;
    private final AuthenticatedUserContext userContext;

    /**
     * Creates the task history query service.
     *
     * @param taskMapper MyBatis task-history mapper
     * @param userContext verified JWT identity provider
     * @implNote Called by Spring dependency injection at application startup.
     */
    public WorkflowTaskQueryService(
            WorkflowTaskQueryMapper taskMapper,
            AuthenticatedUserContext userContext
    ) {
        this.taskMapper = taskMapper;
        this.userContext = userContext;
    }

    /**
     * Lists recent tasks owned by the authenticated user.
     *
     * @param requestedLimit requested number of tasks
     * @return newest-first task summaries, bounded to 100 rows
     * @implNote Called by TaskController.list. Both tenant and user IDs are read
     *           from the verified principal; neither can be overridden by query params.
     */
    public List<WorkflowTaskSummary> listRecentTasks(int requestedLimit) {
        AuthenticatedUser user = userContext.requireUser();
        int limit = requestedLimit <= 0
                ? DEFAULT_LIMIT
                : Math.min(requestedLimit, MAX_LIMIT);
        return taskMapper.findRecentTasks(user.tenantId(), user.userId(), limit);
    }
}
