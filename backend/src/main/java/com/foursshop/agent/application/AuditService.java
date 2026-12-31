package com.foursshop.agent.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foursshop.agent.infrastructure.persistence.mapper.AuditMapper;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * Application service for writing immutable audit events.
 *
 * <p>Callers provide only non-secret business metadata. Passwords, JWTs, API
 * keys and complete document contents must never be written to the audit log.</p>
 */
@Service
public class AuditService {

    private final AuditMapper auditMapper;
    private final ObjectMapper objectMapper;

    /**
     * Creates the audit application service.
     *
     * @param auditMapper MyBatis insert mapper
     * @param objectMapper Jackson serializer for the JSONB detail column
     * @implNote Called by Spring dependency injection at application startup.
     */
    public AuditService(AuditMapper auditMapper, ObjectMapper objectMapper) {
        this.auditMapper = auditMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * Records one business or security event in PostgreSQL.
     *
     * @param tenantId owning tenant UUID
     * @param actorUserId authenticated actor UUID
     * @param action stable event code such as KNOWLEDGE_DOCUMENT_PUBLISHED
     * @param resourceType resource category
     * @param resourceId affected resource identifier
     * @param details non-sensitive structured event attributes
     * @return no return value
     * @throws IllegalStateException when serialization or persistence fails
     * @implNote Called by knowledge ingestion and lifecycle services inside their
     *           database transaction so the audit event commits with the state change.
     */
    public void record(
            UUID tenantId,
            UUID actorUserId,
            String action,
            String resourceType,
            String resourceId,
            Map<String, Object> details
    ) {
        final String detailJson;
        try {
            detailJson = objectMapper.writeValueAsString(details);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Audit event details could not be serialized.", exception);
        }

        int rows = auditMapper.insertEvent(
                tenantId, actorUserId, action, resourceType, resourceId, detailJson);
        if (rows != 1) {
            throw new IllegalStateException("Audit event could not be persisted.");
        }
    }
}
