package com.foursshop.agent.application;

import com.foursshop.agent.infrastructure.persistence.mapper.ConversationMapper;
import com.foursshop.agent.infrastructure.persistence.mapper.DealershipQueryMapper;
import com.foursshop.agent.infrastructure.persistence.record.MaintenancePlanSummary;
import com.foursshop.agent.infrastructure.persistence.record.PartSummary;
import com.foursshop.agent.infrastructure.persistence.record.RepairOrderSummary;
import com.foursshop.agent.infrastructure.persistence.record.VehicleSummary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.UUID;

/**
 * Application service exposing tenant-scoped, read-only dealership queries.
 *
 * <p>The current demo resolves a fixed synthetic tenant. Before production use,
 * this resolver must be replaced by the authenticated principal's tenant claim.</p>
 */
@Service
@Transactional(readOnly = true)
public class DealershipQueryService {

    private static final String DEMO_TENANT_CODE = "DEMO-4S";
    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 50;

    private final DealershipQueryMapper queryMapper;
    private final ConversationMapper conversationMapper;

    /**
     * Creates the query service.
     *
     * @param queryMapper tenant-scoped dealership SQL mapper
     * @param conversationMapper mapper used to resolve the demo tenant UUID
     * @implNote Called by Spring dependency injection at application startup.
     */
    public DealershipQueryService(
            DealershipQueryMapper queryMapper,
            ConversationMapper conversationMapper
    ) {
        this.queryMapper = queryMapper;
        this.conversationMapper = conversationMapper;
    }

    /**
     * Searches vehicle master data within the demo tenant.
     *
     * @param keyword VIN, plate, brand or model fragment
     * @param requestedLimit requested maximum number of rows
     * @return vehicle summaries; empty when no records match
     * @implNote Called by {@code DealershipReadTools.lookupVehicle} when the LLM
     *           requests a vehicle lookup.
     */
    public List<VehicleSummary> searchVehicles(String keyword, int requestedLimit) {
        return queryMapper.searchVehicles(resolveTenantId(), requireKeyword(keyword),
                normalizeLimit(requestedLimit));
    }

    /**
     * Searches repair order status and diagnosis information.
     *
     * @param keyword repair order number, VIN or plate fragment
     * @param requestedLimit requested maximum number of rows
     * @return repair order summaries; empty when no records match
     * @implNote Called by {@code DealershipReadTools.lookupRepairOrder}.
     */
    public List<RepairOrderSummary> searchRepairOrders(String keyword, int requestedLimit) {
        return queryMapper.searchRepairOrders(resolveTenantId(), requireKeyword(keyword),
                normalizeLimit(requestedLimit));
    }

    /**
     * Searches spare-part catalogue and recorded stock quantity.
     *
     * @param keyword part number, name or brand fragment
     * @param requestedLimit requested maximum number of rows
     * @return part summaries; empty when no records match
     * @implNote Called by {@code DealershipReadTools.searchParts}.
     */
    public List<PartSummary> searchParts(String keyword, int requestedLimit) {
        return queryMapper.searchParts(resolveTenantId(), requireKeyword(keyword),
                normalizeLimit(requestedLimit));
    }

    /**
     * Finds a maintenance plan matching both model code and mileage range.
     *
     * @param modelCode canonical model code such as CAMRY-2024
     * @param mileageKm current mileage in kilometres
     * @return matching maintenance plan summaries
     * @implNote Called by {@code DealershipReadTools.getMaintenancePlan}.
     */
    public List<MaintenancePlanSummary> findMaintenancePlans(String modelCode, int mileageKm) {
        if (!StringUtils.hasText(modelCode) || modelCode.length() > 80) {
            throw new IllegalArgumentException("A valid model code is required.");
        }
        if (mileageKm < 0) {
            throw new IllegalArgumentException("Mileage must not be negative.");
        }
        return queryMapper.findMaintenancePlans(resolveTenantId(), modelCode.trim(), mileageKm);
    }

    /**
     * Resolves the demo tenant UUID without accepting a tenant ID from the model.
     *
     * @return active demo tenant UUID
     * @throws IllegalStateException when demo tenant data has not been initialized
     * @implNote Called internally by every public query method. Production code
     *           must resolve the tenant from the authenticated security principal.
     */
    private UUID resolveTenantId() {
        UUID tenantId = conversationMapper.findTenantIdByCode(DEMO_TENANT_CODE);
        if (tenantId == null) {
            throw new IllegalStateException("Demo tenant is not initialized.");
        }
        return tenantId;
    }

    /**
     * Validates and normalizes a search keyword.
     *
     * @param keyword raw keyword supplied by the caller or LLM tool
     * @return trimmed keyword safe to bind as a SQL parameter
     * @throws IllegalArgumentException when keyword is blank or too long
     * @implNote Called by vehicle, repair-order and part search methods.
     */
    private String requireKeyword(String keyword) {
        if (!StringUtils.hasText(keyword) || keyword.trim().length() > 100) {
            throw new IllegalArgumentException("Search keyword must contain 1 to 100 characters.");
        }
        return keyword.trim();
    }

    /**
     * Clamps a requested page size to a safe bounded range.
     *
     * @param requestedLimit caller requested result limit
     * @return normalized limit between 1 and 50
     * @implNote Called by list-search methods before MyBatis execution.
     */
    private int normalizeLimit(int requestedLimit) {
        if (requestedLimit <= 0) {
            return DEFAULT_LIMIT;
        }
        return Math.min(requestedLimit, MAX_LIMIT);
    }
}
