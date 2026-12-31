package com.foursshop.agent.application;

import com.foursshop.agent.security.AuthenticatedUserContext;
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
 * <p>Tenant identity and role grants are taken from the verified JWT principal.
 * The model and browser cannot supply or override these security attributes.</p>
 */
@Service
@Transactional(readOnly = true)
public class DealershipQueryService {

    private static final int DEFAULT_LIMIT = 10;
    private static final int MAX_LIMIT = 50;

    private final DealershipQueryMapper queryMapper;
    private final AuthenticatedUserContext userContext;

    /**
     * Creates the query service.
     *
     * @param queryMapper tenant-scoped dealership SQL mapper
     * @param userContext verified tenant and role context
     * @implNote Called by Spring dependency injection at application startup.
     */
    public DealershipQueryService(
            DealershipQueryMapper queryMapper,
            AuthenticatedUserContext userContext
    ) {
        this.queryMapper = queryMapper;
        this.userContext = userContext;
    }

    /**
     * Searches vehicle master data within the authenticated tenant.
     *
     * @param keyword VIN, plate, brand or model fragment
     * @param requestedLimit requested maximum number of rows
     * @return vehicle summaries; empty when no records match
     * @implNote Called by {@code DealershipReadTools.lookupVehicle} when the LLM
     *           requests a vehicle lookup.
     */
    public List<VehicleSummary> searchVehicles(String keyword, int requestedLimit) {
        userContext.requireAnyRole(
                "SALES_ADVISOR", "SERVICE_ADVISOR", "TECHNICIAN",
                "PARTS_SPECIALIST", "STORE_MANAGER", "GROUP_ADMIN"
        );
        return queryMapper.searchVehicles(resolveTenantId(), requireKeyword(keyword),
                normalizeLimit(requestedLimit));
    }

    /**
     * Searches the pre-sales vehicle model catalogue.
     *
     * @param keyword model, brand, body style or feature keyword
     * @param requestedLimit requested maximum number of rows
     * @return matching active model catalogue entries
     * @implNote Called by DealershipReadTools.searchVehicleModels and the
     *           no-model Agent fallback for vehicle-sales intent.
     */
    public List<com.foursshop.agent.infrastructure.persistence.record.VehicleModelSummary>
    searchVehicleModels(String keyword, int requestedLimit) {
        userContext.requireAnyRole("SALES_ADVISOR", "STORE_MANAGER", "GROUP_ADMIN", "CUSTOMER");
        return queryMapper.searchVehicleModels(
                resolveTenantId(), requireKeyword(keyword), normalizeLimit(requestedLimit));
    }

    /**
     * Searches repair order status and diagnosis information after role validation.
     *
     * @param keyword repair order number, VIN or plate fragment
     * @param requestedLimit requested maximum number of rows
     * @return repair order summaries; empty when no records match
     * @implNote Called by {@code DealershipReadTools.lookupRepairOrder}.
     */
    public List<RepairOrderSummary> searchRepairOrders(String keyword, int requestedLimit) {
        userContext.requireAnyRole("SERVICE_ADVISOR", "TECHNICIAN", "STORE_MANAGER", "GROUP_ADMIN");
        return queryMapper.searchRepairOrders(resolveTenantId(), requireKeyword(keyword),
                normalizeLimit(requestedLimit));
    }

    /**
     * Searches spare-part catalogue and recorded stock quantity after role validation.
     *
     * @param keyword part number, name or brand fragment
     * @param requestedLimit requested maximum number of rows
     * @return part summaries; empty when no records match
     * @implNote Called by {@code DealershipReadTools.searchParts}.
     */
    public List<PartSummary> searchParts(String keyword, int requestedLimit) {
        userContext.requireAnyRole("PARTS_SPECIALIST", "SERVICE_ADVISOR", "TECHNICIAN", "STORE_MANAGER", "GROUP_ADMIN");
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
        userContext.requireAnyRole("SALES_ADVISOR", "SERVICE_ADVISOR", "TECHNICIAN", "STORE_MANAGER", "GROUP_ADMIN", "CUSTOMER");
        return queryMapper.findMaintenancePlans(resolveTenantId(), modelCode.trim(), mileageKm);
    }

    /**
     * Resolves the authenticated tenant UUID without accepting a tenant ID from the model.
     *
     * @return authenticated tenant UUID
     * @throws org.springframework.security.access.AccessDeniedException when no verified principal exists
     * @implNote Called internally by every public query method. Production code
     *           reads the tenant from the authenticated security principal.
     */
    private UUID resolveTenantId() {
        return userContext.requireUser().tenantId();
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
