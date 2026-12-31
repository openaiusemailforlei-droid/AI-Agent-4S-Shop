package com.foursshop.agent.infrastructure.persistence.record;

/**
 * Read-only spare-part inventory projection.
 *
 * @param partNo spare-part number
 * @param partName spare-part display name
 * @param brand compatible/associated brand
 * @param unitPrice current recorded unit price
 * @param stockQty recorded stock quantity
 */
public record PartSummary(
        String partNo,
        String partName,
        String brand,
        java.math.BigDecimal unitPrice,
        Integer stockQty
) {
}
