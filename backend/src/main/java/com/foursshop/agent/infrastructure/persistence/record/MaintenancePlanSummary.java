package com.foursshop.agent.infrastructure.persistence.record;

/**
 * Read-only maintenance plan projection.
 *
 * @param modelCode canonical vehicle model code
 * @param mileageFromKm lower mileage boundary
 * @param mileageToKm upper mileage boundary
 * @param intervalMonths time interval in months
 * @param planName maintenance plan display name
 * @param serviceItems maintenance items maintained by the dealership
 */
public record MaintenancePlanSummary(
        String modelCode,
        Integer mileageFromKm,
        Integer mileageToKm,
        Integer intervalMonths,
        String planName,
        String serviceItems
) {
}
