package com.foursshop.agent.application;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foursshop.agent.application.dto.HandoffRequest;
import com.foursshop.agent.infrastructure.persistence.mapper.WorkflowHandoffMapper;
import com.foursshop.agent.security.AuthenticatedUser;
import com.foursshop.agent.security.AuthenticatedUserContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests authorization and state-transition rules for human handoff requests.
 */
class WorkflowHandoffServiceTest {

    private WorkflowHandoffMapper mapper;
    private AuthenticatedUserContext userContext;
    private AuthenticatedUser user;
    private WorkflowHandoffService service;

    /**
     * Creates a verified principal and mocked persistence dependencies.
     *
     * @implNote Invoked by JUnit before each test.
     */
    @BeforeEach
    void setUp() {
        mapper = mock(WorkflowHandoffMapper.class);
        userContext = mock(AuthenticatedUserContext.class);
        user = new AuthenticatedUser(
                UUID.randomUUID(), UUID.randomUUID(),
                "demo.user", "Demo User", List.of("SERVICE_ADVISOR"));
        when(userContext.requireUser()).thenReturn(user);
        service = new WorkflowHandoffService(mapper, userContext, new ObjectMapper());
    }

    /**
     * Rejects a handoff when the task is not owned by the authenticated user.
     *
     * @implNote Verifies that neither a task transition nor a handoff insert occurs.
     */
    @Test
    void requestHandoffShouldRejectTaskOutsideCurrentUserScope() {
        UUID taskId = UUID.randomUUID();
        when(mapper.countOwnedTask(taskId, user.tenantId(), user.userId())).thenReturn(0);

        assertThrows(AccessDeniedException.class,
                () -> service.requestHandoff(taskId, new HandoffRequest("USER_REQUEST")));

        verify(mapper, never()).moveTaskToWaitingHuman(eq(taskId), eq(user.tenantId()));
        verify(mapper, never()).insertHandoff(
                org.mockito.ArgumentMatchers.any(), eq(taskId), eq(user.tenantId()),
                eq(user.userId()), anyString(), anyString());
    }

    /**
     * Rejects arbitrary reason text so that handoff categories remain controlled.
     *
     * @implNote Verifies validation occurs before database access.
     */
    @Test
    void requestHandoffShouldRejectUnknownReasonCode() {
        assertThrows(IllegalArgumentException.class,
                () -> service.requestHandoff(UUID.randomUUID(),
                        new HandoffRequest("please call me at my phone number")));

        verify(mapper, never()).countOwnedTask(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    /**
     * Creates a handoff only after the eligible task transition succeeds.
     *
     * @implNote Uses a synthetic task UUID and confirms the generated handoff ID is returned.
     */
    @Test
    void requestHandoffShouldMoveEligibleTaskAndInsertHandoff() {
        UUID taskId = UUID.randomUUID();
        when(mapper.countOwnedTask(taskId, user.tenantId(), user.userId())).thenReturn(1);
        when(mapper.moveTaskToWaitingHuman(taskId, user.tenantId())).thenReturn(1);
        when(mapper.insertHandoff(
                org.mockito.ArgumentMatchers.any(), eq(taskId), eq(user.tenantId()),
                eq(user.userId()), eq("USER_REQUEST"), anyString())).thenReturn(1);

        UUID handoffId = service.requestHandoff(taskId, new HandoffRequest("USER_REQUEST"));

        org.junit.jupiter.api.Assertions.assertNotNull(handoffId);
        verify(mapper).moveTaskToWaitingHuman(taskId, user.tenantId());
        verify(mapper).insertHandoff(
                org.mockito.ArgumentMatchers.any(), eq(taskId), eq(user.tenantId()),
                eq(user.userId()), eq("USER_REQUEST"), anyString());
    }

    /**
     * Prevents handoff creation if the task has already left an eligible state.
     *
     * @implNote Models a concurrent completion or prior handoff winning the state transition.
     */
    @Test
    void requestHandoffShouldRejectConcurrentStateTransition() {
        UUID taskId = UUID.randomUUID();
        when(mapper.countOwnedTask(taskId, user.tenantId(), user.userId())).thenReturn(1);
        when(mapper.moveTaskToWaitingHuman(taskId, user.tenantId())).thenReturn(0);

        assertThrows(IllegalStateException.class,
                () -> service.requestHandoff(taskId, new HandoffRequest("USER_REQUEST")));

        verify(mapper, never()).insertHandoff(
                org.mockito.ArgumentMatchers.any(), eq(taskId), eq(user.tenantId()),
                eq(user.userId()), anyString(), anyString());
    }

    /**
     * Limits handoff inbox access to dealership staff and the current tenant.
     *
     * @implNote Replaces the verified principal with a customer role for this test.
     */
    @Test
    void listOpenHandoffsShouldRejectCustomerRole() {
        AuthenticatedUser customer = new AuthenticatedUser(
                user.userId(), user.tenantId(), "customer", "Customer", List.of("CUSTOMER"));
        when(userContext.requireUser()).thenReturn(customer);

        assertThrows(AccessDeniedException.class, service::listOpenHandoffs);
        verify(mapper, never()).findOpenHandoffs(user.tenantId());
    }
}
