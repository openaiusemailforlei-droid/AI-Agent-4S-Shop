package com.foursshop.agent.security;

import java.util.List;
import java.util.UUID;

/**
 * Verified user identity placed in Spring Security after JWT validation.
 *
 * @param userId authenticated user UUID
 * @param tenantId authenticated tenant UUID
 * @param username login name
 * @param displayName user-facing name
 * @param roles trusted role codes loaded from IAM
 */
public record AuthenticatedUser(
        UUID userId,
        UUID tenantId,
        String username,
        String displayName,
        List<String> roles
) {
}
