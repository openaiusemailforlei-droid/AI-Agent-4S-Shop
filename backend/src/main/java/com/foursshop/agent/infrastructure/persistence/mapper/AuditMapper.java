package com.foursshop.agent.infrastructure.persistence.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.UUID;

/**
 * MyBatis persistence contract for security and business audit events.
 */
@Mapper
public interface AuditMapper {

    /**
     * Inserts one immutable audit event.
     *
     * @param tenantId tenant that owns the audited action
     * @param actorUserId authenticated actor UUID
     * @param action stable action code
     * @param resourceType resource category
     * @param resourceId resource identifier
     * @param detailJson serialized, non-secret event details
     * @return inserted row count
     * @implNote Called by AuditService.record. SQL is defined in AuditMapper.xml.
     */
    int insertEvent(
            @Param("tenantId") UUID tenantId,
            @Param("actorUserId") UUID actorUserId,
            @Param("action") String action,
            @Param("resourceType") String resourceType,
            @Param("resourceId") String resourceId,
            @Param("detailJson") String detailJson
    );
}
