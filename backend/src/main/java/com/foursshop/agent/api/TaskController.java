package com.foursshop.agent.api;

import com.foursshop.agent.application.WorkflowTaskQueryService;
import com.foursshop.agent.application.WorkflowHandoffService;
import com.foursshop.agent.application.dto.HandoffRequest;
import com.foursshop.agent.infrastructure.persistence.record.HandoffSummary;
import jakarta.validation.Valid;
import com.foursshop.agent.infrastructure.persistence.record.WorkflowTaskSummary;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Read-only task centre endpoints.
 */
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final WorkflowTaskQueryService taskQueryService;
    private final WorkflowHandoffService handoffService;

    /**
     * Creates the task controller.
     *
     * @param taskQueryService task history application service
     * @implNote Called by Spring MVC dependency injection at application startup.
     */
    public TaskController(
            WorkflowTaskQueryService taskQueryService,
            WorkflowHandoffService handoffService
    ) {
        this.taskQueryService = taskQueryService;
        this.handoffService = handoffService;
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

    /**
     * Requests human assistance for a task owned by the authenticated user.
     *
     * @param taskId task UUID from the URL
     * @param request validated handoff reason code
     * @return created handoff UUID and OPEN status
     * @implNote Called by the React task centre through POST
     *           /api/v1/tasks/{taskId}/handoff. The service validates ownership
     *           and atomically changes RUNNING to WAITING_HUMAN.
     */
    @PostMapping("/{taskId}/handoff")
    public java.util.Map<String, String> requestHandoff(
            @PathVariable UUID taskId,
            @Valid @RequestBody HandoffRequest request
    ) {
        UUID handoffId = handoffService.requestHandoff(taskId, request);
        return java.util.Map.of("handoffId", handoffId.toString(), "status", "OPEN");
    }

    /**
     * Lists open handoffs in the authenticated tenant for dealership staff.
     *
     * @return open handoff inbox
     * @implNote Called by staff UI through GET /api/v1/tasks/handoffs.
     *           WorkflowHandoffService enforces staff roles and tenant scope.
     */
    @GetMapping("/handoffs")
    public List<HandoffSummary> handoffInbox() {
        return handoffService.listOpenHandoffs();
    }
}
