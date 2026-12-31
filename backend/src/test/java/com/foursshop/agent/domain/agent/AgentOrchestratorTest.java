package com.foursshop.agent.domain.agent;

import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import com.foursshop.agent.domain.skill.SkillRegistry;
import com.foursshop.agent.domain.tool.DealershipReadTools;
import com.foursshop.agent.infrastructure.persistence.mapper.SkillMapper;
import com.foursshop.agent.infrastructure.persistence.record.SkillRow;
import com.foursshop.agent.infrastructure.persistence.record.VehicleSummary;
import com.foursshop.agent.infrastructure.persistence.record.VehicleModelSummary;
import com.foursshop.agent.security.AuthenticatedUser;
import com.foursshop.agent.security.AuthenticatedUserContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the LangGraph4j workflow and its no-model read-only fallback.
 */
class AgentOrchestratorTest {

    private DealershipReadTools readTools;
    private AuthenticatedUserContext userContext;
    private AgentOrchestrator orchestrator;
    private final String demoVin = "DEMO-VIN-0000000001";

    /**
     * Builds a graph with a database-backed Skill registry and no LLM provider.
     *
     * @return no return value
     * @throws Exception when LangGraph4j rejects the graph definition
     * @implNote Called by JUnit before each test method.
     */
    @BeforeEach
    void setUp() throws Exception {
        SkillMapper skillMapper = mock(SkillMapper.class);
        when(skillMapper.findEnabledSkills()).thenReturn(List.of(
                new SkillRow(
                        "vehicle-profile",
                        "VEHICLE",
                        "车辆档案查询",
                        "车辆信息|车辆|VIN",
                        "vehicle.lookup",
                        "vin_or_plate"
                ),
                new SkillRow(
                        "vehicle-sales",
                        "SALES",
                        "车型推荐和购车咨询",
                        "买车|车型|配置|suv",
                        "vehicle_model_search",
                        ""
                )
        ));

        ObjectProvider<ChatClient> chatClientProvider = mock(ObjectProvider.class);
        when(chatClientProvider.getIfAvailable()).thenReturn(null);

        readTools = mock(DealershipReadTools.class);
        userContext = mock(AuthenticatedUserContext.class);
        when(userContext.requireUser()).thenReturn(new AuthenticatedUser(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "demo.admin",
                "Demo Admin",
                List.of("SERVICE_ADVISOR")
        ));

        orchestrator = new AgentOrchestrator(
                chatClientProvider,
                new SkillRegistry(skillMapper),
                readTools,
                userContext
        );
    }

    /**
     * Executes a vehicle lookup through the deterministic fallback when no LLM is configured.
     *
     * @return no return value
     * @throws Exception when graph execution fails
     * @implNote Invoked by JUnit. The graph should call the same read-only tool adapter
     *           that Spring AI would use when a model provider is configured.
     */
    @Test
    void shouldQueryVehicleWithoutModelApiKey() throws Exception {
        when(readTools.lookupVehicle(demoVin)).thenReturn(List.of(
                new VehicleSummary(
                        demoVin, "DEMO-PLATE-01", "Toyota", "Camry",
                        2024, "2.0 Luxury", 18000
                )
        ));

        ChatResponse response = orchestrator.run(
                new ChatRequest("session-1", "请查询车辆信息 " + demoVin),
                "",
                "",
                AgentProgressListener.NO_OP
        );

        assertEquals("COMPLETED", response.status());
        assertTrue(response.answer().contains("Toyota Camry"));
        verify(readTools).lookupVehicle(demoVin);
    }

    /**
     * Searches the pre-sales model catalogue without requiring a model API key.
     *
     * @return no return value
     * @throws Exception when graph execution fails
     * @implNote Invoked by JUnit to verify the sales Skill calls the tenant-scoped
     *           vehicle catalogue tool and formats the returned model data.
     */
    @Test
    void shouldSearchVehicleCatalogueWithoutModelApiKey() throws Exception {
        when(readTools.searchVehicleModels("SUV")).thenReturn(List.of(
                new VehicleModelSummary(
                        "RAV4-2024", "Toyota", "RAV4", 2024,
                        "Premium Demo", "SUV", "Gasoline", 5,
                        "Synthetic family SUV configuration."
                )
        ));

        ChatResponse response = orchestrator.run(
                new ChatRequest("session-sales", "请推荐适合家庭使用的 SUV"),
                "",
                "",
                AgentProgressListener.NO_OP
        );

        assertEquals("COMPLETED", response.status());
        assertTrue(response.answer().contains("Toyota RAV4"));
        verify(readTools).searchVehicleModels("SUV");
    }

    /**
     * Pauses the graph and asks for a VIN when a vehicle query has no identifier.
     *
     * @return no return value
     * @throws Exception when graph execution fails
     * @implNote Invoked by JUnit. Verifies that missing required input prevents
     *           the downstream database tool from being called.
     */
    @Test
    void shouldAskForVehicleIdentifierBeforeCallingTool() throws Exception {
        ChatResponse response = orchestrator.run(
                new ChatRequest("session-2", "请查询我的车辆信息"),
                "",
                "",
                AgentProgressListener.NO_OP
        );

        assertEquals("WAITING_USER_INPUT", response.status());
        assertTrue(response.answer().contains("VIN 或车牌号"));
        verify(readTools, never()).lookupVehicle(demoVin);
    }
}
