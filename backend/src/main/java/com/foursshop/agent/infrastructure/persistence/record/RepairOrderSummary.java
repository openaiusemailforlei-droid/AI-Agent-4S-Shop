package com.foursshop.agent.infrastructure.persistence.record;

/**
 * Read-only repair order projection.
 *
 * @param orderNo repair order number
 * @param vin vehicle identification number
 * @param plateNo registration plate number
 * @param model vehicle model
 * @param status current repair order status
 * @param diagnosis recorded diagnosis or work description
 * @param estimatedAmount estimated repair amount, if available
 */
public record RepairOrderSummary(
        String orderNo,
        String vin,
        String plateNo,
        String model,
        String status,
        String diagnosis,
        java.math.BigDecimal estimatedAmount
) {
}
