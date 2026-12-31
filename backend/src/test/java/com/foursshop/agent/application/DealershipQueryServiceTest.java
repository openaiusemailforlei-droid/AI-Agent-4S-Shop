package com.foursshop.agent.application;

import com.foursshop.agent.infrastructure.persistence.mapper.DealershipQueryMapper;
import com.foursshop.agent.infrastructure.persistence.record.VehicleSummary;
import com.foursshop.agent.security.AuthenticatedUser;
import com.foursshop.agent.security.AuthenticatedUserContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Unit tests for tenant scoping and validation in dealership queries. */
class DealershipQueryServiceTest {
    private DealershipQueryMapper queryMapper;
    private AuthenticatedUserContext userContext;
    private DealershipQueryService service;
    private AuthenticatedUser user;

    /** Creates mocked persistence and authenticated-principal dependencies before each test. */
    @BeforeEach
    void setUp() {
        queryMapper = mock(DealershipQueryMapper.class);
        userContext = mock(AuthenticatedUserContext.class);
        user = new AuthenticatedUser(UUID.randomUUID(), UUID.randomUUID(),
                "demo.user", "Demo User", List.of("SALES_ADVISOR"));
        when(userContext.requireAnyRole(any(String[].class))).thenReturn(user);
        when(userContext.requireUser()).thenReturn(user);
        service = new DealershipQueryService(queryMapper, userContext);
    }

    /** Verifies tenant scoping and maximum row-limit clamping; called by JUnit. */
    @Test
    void searchVehiclesShouldApplyTenantAndMaximumLimit() {
        when(queryMapper.searchVehicles(user.tenantId(), "Camry", 50))
                .thenReturn(List.of(new VehicleSummary("VIN-1", "PLATE-1",
                        "Toyota", "Camry", 2024, "LE", 10000)));
        List<VehicleSummary> result = service.searchVehicles(" Camry ", 500);
        assertEquals(1, result.size());
        verify(queryMapper).searchVehicles(user.tenantId(), "Camry", 50);
    }

    /** Verifies invalid mileage is rejected before database access; called by JUnit. */
    @Test
    void maintenancePlanShouldRejectNegativeMileage() {
        assertThrows(IllegalArgumentException.class,
                () -> service.findMaintenancePlans("CAMRY-2024", -1));
    }
}
