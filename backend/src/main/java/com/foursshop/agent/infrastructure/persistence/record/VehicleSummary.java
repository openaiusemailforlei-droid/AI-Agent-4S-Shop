package com.foursshop.agent.infrastructure.persistence.record;

/**
 * Read-only vehicle search projection.
 *
 * @param vin vehicle identification number
 * @param plateNo registration plate number
 * @param brand vehicle brand
 * @param model vehicle model
 * @param modelYear model year
 * @param trimName trim/configuration name
 * @param mileageKm current recorded mileage
 */
public record VehicleSummary(
        String vin,
        String plateNo,
        String brand,
        String model,
        Integer modelYear,
        String trimName,
        Integer mileageKm
) {
}
