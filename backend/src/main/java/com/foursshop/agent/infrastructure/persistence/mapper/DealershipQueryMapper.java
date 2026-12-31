package com.foursshop.agent.infrastructure.persistence.mapper;

import com.foursshop.agent.infrastructure.persistence.record.MaintenancePlanSummary;
import com.foursshop.agent.infrastructure.persistence.record.PartSummary;
import com.foursshop.agent.infrastructure.persistence.record.RepairOrderSummary;
import com.foursshop.agent.infrastructure.persistence.record.VehicleSummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.UUID;

/**
 * Tenant-scoped, read-only SQL access for dealership business information.
 *
 * <p>Every query requires an explicit tenant UUID. No method accepts arbitrary
 * SQL fragments or performs a business mutation.</p>
 */
@Mapper
public interface DealershipQueryMapper {

    /**
     * Searches vehicles by VIN, plate number, brand or model.
     *
     * @param tenantId owning tenant UUID
     * @param keyword user-provided search keyword
     * @param limit maximum result count, clamped by the service layer
     * @return matching vehicle summaries
     * @implNote Called by {@code DealershipQueryService.searchVehicles}.
     */
    List<VehicleSummary> searchVehicles(
            @Param("tenantId") UUID tenantId,
            @Param("keyword") String keyword,
            @Param("limit") int limit
    );

    /**
     * Searches the tenant's pre-sales vehicle model catalogue.
     *
     * @param tenantId owning tenant UUID
     * @param keyword model, brand, body style or feature keyword
     * @param limit maximum result count
     * @return matching vehicle model catalogue entries
     * @implNote Called by DealershipQueryService.searchVehicleModels.
     */
    List<com.foursshop.agent.infrastructure.persistence.record.VehicleModelSummary>
    searchVehicleModels(
            @Param("tenantId") UUID tenantId,
            @Param("keyword") String keyword,
            @Param("limit") int limit
    );

    /**
     * Searches repair orders by order number, VIN or plate number.
     *
     * @param tenantId owning tenant UUID
     * @param keyword user-provided search keyword
     * @param limit maximum result count
     * @return matching repair order summaries
     * @implNote Called by {@code DealershipQueryService.searchRepairOrders}.
     */
    List<RepairOrderSummary> searchRepairOrders(
            @Param("tenantId") UUID tenantId,
            @Param("keyword") String keyword,
            @Param("limit") int limit
    );

    /**
     * Searches spare parts by part number, name or brand.
     *
     * @param tenantId owning tenant UUID
     * @param keyword user-provided search keyword
     * @param limit maximum result count
     * @return matching part and current inventory summaries
     * @implNote Called by {@code DealershipQueryService.searchParts}.
     */
    List<PartSummary> searchParts(
            @Param("tenantId") UUID tenantId,
            @Param("keyword") String keyword,
            @Param("limit") int limit
    );

    /**
     * Finds maintenance plans for a vehicle model and mileage.
     *
     * @param tenantId owning tenant UUID
     * @param modelCode canonical vehicle model code
     * @param mileageKm current vehicle mileage
     * @return matching maintenance plans
     * @implNote Called by {@code DealershipQueryService.findMaintenancePlans}.
     */
    List<MaintenancePlanSummary> findMaintenancePlans(
            @Param("tenantId") UUID tenantId,
            @Param("modelCode") String modelCode,
            @Param("mileageKm") int mileageKm
    );
}
