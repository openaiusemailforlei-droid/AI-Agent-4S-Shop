package com.foursshop.agent.infrastructure.persistence.mapper;

import com.foursshop.agent.infrastructure.persistence.record.UserAccountRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * MyBatis mapper for user authentication and role lookup.
 */
@Mapper
public interface AuthMapper {

    /**
     * Loads an active user and all assigned role codes by username.
     *
     * @param tenantCode tenant business code
     * @param username login name supplied to the authentication endpoint
     * @return account projection, or null when no matching user exists
     * @implNote Called by AuthenticationService.login before password verification.
     */
    UserAccountRow findByUsername(
            @Param("tenantCode") String tenantCode,
            @Param("username") String username
    );
}
