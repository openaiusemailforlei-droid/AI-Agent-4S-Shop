package com.foursshop.agent.application;

import com.foursshop.agent.infrastructure.persistence.mapper.WorkflowTaskQueryMapper;
import com.foursshop.agent.infrastructure.persistence.record.WorkflowTaskSummary;
import com.foursshop.agent.security.AuthenticatedUser;
import com.foursshop.agent.security.AuthenticatedUserContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests task-history ownership and safe result-limit handling.
 */
class WorkflowTaskQueryServiceTest {

    private WorkflowTaskQueryMapper taskMapper;
    private AuthenticatedUserContext userContext;
    private AuthenticatedUser user;
    private WorkflowTaskQueryService service;

    /**
     * Creates mocked task persistence and a verified user principal.
     *
     * @return no return value
     * @implNote Called by JUnit before each test.
     */
    @BeforeEach
    void setUp() {
        taskMapper = mock(WorkflowTaskQueryMapper.class);
        userContext = mock(AuthenticatedUserContext.class);
        user = new AuthenticatedUser(
                UUID.randomUUID(), UUID.randomUUID(),
                "demo.user", "Demo User", List.of("SERVICE_ADVISOR"));
        when(userContext.requireUser()).thenReturn(user);
        service = new WorkflowTaskQueryService(taskMapper, userContext);
    }

    /**
     * Ensures the mapper receives tenant/user IDs from the authenticated principal.
     *
     * @return no return value
     * @implNote Invoked by JUnit to verify user-scoped task history.
     */
    @Test
    void listRecentTasksShouldUseAuthenticatedOwnershipAndClampLimit() {
        when(taskMapper.findRecentTasks(user.tenantId(), user.userId(), 100))
                .thenReturn(List.of(new WorkflowTaskSummary(
                        UUID.randomUUID(), "CHAT", "COMPLETED",
                        "查询车辆信息", "查询完成", null,
                        OffsetDateTime.now(), OffsetDateTime.now()
                )));

        List<WorkflowTaskSummary> result = service.listRecentTasks(500);

        assertEquals(1, result.size());
        verify(taskMapper).findRecentTasks(user.tenantId(), user.userId(), 100);
    }
}
