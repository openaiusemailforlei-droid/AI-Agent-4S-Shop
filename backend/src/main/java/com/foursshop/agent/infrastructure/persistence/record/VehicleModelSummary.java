package com.foursshop.agent.infrastructure.persistence.record;

/**
 * Read-only projection of an active pre-sales vehicle model catalogue entry.
 *
 * @param modelCode canonical catalogue model code
 * @param brand manufacturer/brand name
 * @param modelName commercial model name
 * @param modelYear model year
 * @param trimName trim or configuration label
 * @param bodyStyle body style such as SUV or Sedan
 * @param fuelType powertrain/fuel type
 * @param seatingCapacity number of seats
 * @param featureSummary approved catalogue feature summary
 */
public record VehicleModelSummary(
        String modelCode,
        String brand,
        String modelName,
        Integer modelYear,
        String trimName,
        String bodyStyle,
        String fuelType,
        Integer seatingCapacity,
        String featureSummary
) {
}
