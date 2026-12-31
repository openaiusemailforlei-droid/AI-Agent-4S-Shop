package com.foursshop.agent.infrastructure.persistence.record;

import java.util.UUID;

/**
 * Authentication projection loaded from IAM tables.
 *
 * @param userId user primary key
 * @param tenantId owning tenant primary key
 * @param username unique login name within the tenant
 * @param displayName display name
 * @param passwordHash BCrypt password hash
 * @param status account status
 * @param roleCodes comma-delimited role codes assigned to the user
 */
public record UserAccountRow(
        UUID userId,
        UUID tenantId,
        String username,
        String displayName,
        String passwordHash,
        String status,
        String roleCodes
) {
}
