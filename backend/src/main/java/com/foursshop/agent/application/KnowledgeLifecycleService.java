package com.foursshop.agent.application;

import com.foursshop.agent.infrastructure.persistence.mapper.ConversationMapper;
import com.foursshop.agent.infrastructure.persistence.mapper.KnowledgeMapper;
import com.foursshop.agent.infrastructure.persistence.record.KnowledgeDocumentRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Governs knowledge document publication and revocation.
 *
 * <p>Vector records may remain physically present after revocation. Retrieval
 * always validates candidate document IDs against PostgreSQL publication state,
 * so revoked or draft content is never returned as an approved knowledge source.</p>
 */
@Service
public class KnowledgeLifecycleService {

    private static final String DEMO_TENANT_CODE = "DEMO-4S";

    private final KnowledgeMapper knowledgeMapper;
    private final ConversationMapper conversationMapper;

    /**
     * Creates the lifecycle service.
     *
     * @param knowledgeMapper knowledge metadata mapper
     * @param conversationMapper demo tenant resolver
     * @implNote Called by Spring dependency injection at application startup.
     */
    public KnowledgeLifecycleService(
            KnowledgeMapper knowledgeMapper,
            ConversationMapper conversationMapper
    ) {
        this.knowledgeMapper = knowledgeMapper;
        this.conversationMapper = conversationMapper;
    }

    /**
     * Publishes a successfully indexed DRAFT document.
     *
     * @param documentId document UUID from the ingestion response
     * @return publication status and document identifier
     * @throws IllegalArgumentException when the document is not owned by the demo tenant
     * @throws IllegalStateException when the document is not indexed or cannot be published
     * @implNote Called by KnowledgeController.publish. Only indexed documents may
     *           transition to PUBLISHED; retrieval checks this status in PostgreSQL.
     */
    @Transactional
    public LifecycleResult publish(UUID documentId) {
        UUID tenantId = resolveTenantId();
        KnowledgeDocumentRow document = requireDocument(documentId, tenantId);
        if (!"INDEXED".equals(document.indexStatus())) {
            throw new IllegalStateException(
                    "Document must be successfully indexed before publication.");
        }
        if (!"DRAFT".equals(document.status())) {
            throw new IllegalStateException("Only DRAFT documents can be published.");
        }

        int rows = knowledgeMapper.updatePublicationStatus(
                documentId, tenantId, "PUBLISHED", null);
        if (rows != 1) {
            throw new IllegalStateException("Document publication state could not be updated.");
        }
        return new LifecycleResult(documentId.toString(), "PUBLISHED");
    }

    /**
     * Revokes a document so that future retrieval requests exclude its chunks.
     *
     * @param documentId document UUID
     * @param reason mandatory operator explanation
     * @return revocation status and document identifier
     * @throws IllegalArgumentException when the document is not owned by the demo tenant
     * @throws IllegalStateException when the document cannot be revoked
     * @implNote Called by KnowledgeController.revoke. PostgreSQL publication state
     *           is authoritative and is checked after each vector similarity search.
     */
    @Transactional
    public LifecycleResult revoke(UUID documentId, String reason) {
        if (reason == null || reason.isBlank() || reason.trim().length() > 500) {
            throw new IllegalArgumentException("A revocation reason is required.");
        }

        UUID tenantId = resolveTenantId();
        KnowledgeDocumentRow document = requireDocument(documentId, tenantId);
        if (!"PUBLISHED".equals(document.status())) {
            throw new IllegalStateException("Only PUBLISHED documents can be revoked.");
        }

        int rows = knowledgeMapper.updatePublicationStatus(
                documentId, tenantId, "REVOKED", reason.trim());
        if (rows != 1) {
            throw new IllegalStateException("Document revocation state could not be updated.");
        }
        return new LifecycleResult(documentId.toString(), "REVOKED");
    }

    /**
     * Loads a document only when it belongs to the resolved tenant.
     *
     * @param documentId document UUID
     * @param tenantId tenant UUID
     * @return document lifecycle metadata
     * @throws IllegalArgumentException when no tenant-owned document exists
     * @implNote Called by publish and revoke before any state transition.
     */
    private KnowledgeDocumentRow requireDocument(UUID documentId, UUID tenantId) {
        KnowledgeDocumentRow document =
                knowledgeMapper.findDocumentForLifecycle(documentId, tenantId);
        if (document == null) {
            throw new IllegalArgumentException("Knowledge document was not found.");
        }
        return document;
    }

    /**
     * Resolves the synthetic demo tenant.
     *
     * @return tenant UUID
     * @throws IllegalStateException when the demo tenant is missing
     * @implNote Called by publish and revoke. Replace with authenticated tenant context
     *           before enabling production administration.
     */
    private UUID resolveTenantId() {
        UUID tenantId = conversationMapper.findTenantIdByCode(DEMO_TENANT_CODE);
        if (tenantId == null) {
            throw new IllegalStateException("Demo tenant is not initialized.");
        }
        return tenantId;
    }

    /**
     * API response for a publication state transition.
     *
     * @param documentId affected document UUID
     * @param status resulting publication state
     */
    public record LifecycleResult(String documentId, String status) {
    }
}
