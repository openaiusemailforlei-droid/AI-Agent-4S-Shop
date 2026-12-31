package com.foursshop.agent.api;

import com.foursshop.agent.application.WorkflowTaskQueryService;
import com.foursshop.agent.infrastructure.persistence.record.WorkflowTaskSummary;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Read-only task centre endpoints.
 */
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final WorkflowTaskQueryService taskQueryService;

    /**
     * Creates the task controller.
     *
     * @param taskQueryService task history application service
     * @implNote Called by Spring MVC dependency injection at application startup.
     */
    public TaskController(WorkflowTaskQueryService taskQueryService) {
        this.taskQueryService = taskQueryService;
    }

    /**
     * Returns the current user's recent Agent tasks.
     *
     * @param limit requested row count, defaulting to 30 and capped at 100
     * @return tenant- and user-scoped task history
     * @implNote Called by Spring MVC for GET /api/v1/tasks.
     */
    @GetMapping
    public List<WorkflowTaskSummary> list(
            @RequestParam(defaultValue = "30") int limit
    ) {
        return taskQueryService.listRecentTasks(limit);
    }
}
