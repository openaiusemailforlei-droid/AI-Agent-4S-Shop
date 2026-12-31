package com.foursshop.agent.application;

import com.foursshop.agent.infrastructure.persistence.mapper.ConversationMapper;
import com.foursshop.agent.infrastructure.persistence.mapper.DealershipQueryMapper;
import com.foursshop.agent.infrastructure.persistence.record.VehicleSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Unit tests for tenant scoping and validation in dealership queries. */
class DealershipQueryServiceTest {
    private DealershipQueryMapper queryMapper;
    private ConversationMapper conversationMapper;
    private DealershipQueryService service;

    /** Creates mocked persistence dependencies; called by JUnit before each test. */
    @BeforeEach
    void setUp() {
        queryMapper = mock(DealershipQueryMapper.class);
        conversationMapper = mock(ConversationMapper.class);
        service = new DealershipQueryService(queryMapper, conversationMapper);
    }

    /** Verifies tenant scoping and maximum row-limit clamping; called by JUnit. */
    @Test
    void searchVehiclesShouldApplyTenantAndMaximumLimit() {
        UUID tenantId = UUID.randomUUID();
        when(conversationMapper.findTenantIdByCode("DEMO-4S")).thenReturn(tenantId);
        when(queryMapper.searchVehicles(tenantId, "Camry", 50))
                .thenReturn(List.of(new VehicleSummary("VIN-1", "PLATE-1",
                        "Toyota", "Camry", 2024, "LE", 10000)));
        List<VehicleSummary> result = service.searchVehicles(" Camry ", 500);
        assertEquals(1, result.size());
        verify(queryMapper).searchVehicles(tenantId, "Camry", 50);
    }

    /** Verifies invalid mileage is rejected before database access; called by JUnit. */
    @Test
    void maintenancePlanShouldRejectNegativeMileage() {
        assertThrows(IllegalArgumentException.class,
                () -> service.findMaintenancePlans("CAMRY-2024", -1));
    }
}
