package com.foursshop.agent.application;

import com.foursshop.agent.security.AuthenticatedUserContext;
import com.foursshop.agent.infrastructure.persistence.mapper.KnowledgeMapper;
import com.foursshop.agent.infrastructure.persistence.record.KnowledgeDocumentRow;
import com.foursshop.agent.infrastructure.persistence.record.KnowledgeDocumentSummary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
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


    private final KnowledgeMapper knowledgeMapper;
    private final AuthenticatedUserContext userContext;
    private final AuditService auditService;

    /**
     * Creates the lifecycle service.
     *
     * @param knowledgeMapper knowledge metadata mapper
     * @param userContext verified tenant and role context
     * @implNote Called by Spring dependency injection at application startup.
     */
    public KnowledgeLifecycleService(
            KnowledgeMapper knowledgeMapper,
            AuthenticatedUserContext userContext,
            AuditService auditService
    ) {
        this.knowledgeMapper = knowledgeMapper;
        this.userContext = userContext;
        this.auditService = auditService;
    }

    /**
     * Lists the latest knowledge documents belonging to the current tenant.
     *
     * @return up to 200 document summaries ordered by creation time descending
     * @implNote Called by KnowledgeController.list. The tenant is resolved from
     *           the verified JWT principal and is never accepted from query parameters.
     */
    public List<KnowledgeDocumentSummary> list() {
        UUID tenantId = userContext.requireAnyRole(
                "SALES_ADVISOR", "SERVICE_ADVISOR", "TECHNICIAN",
                "PARTS_SPECIALIST", "STORE_MANAGER", "GROUP_ADMIN"
        ).tenantId();
        return knowledgeMapper.findDocumentsForTenant(tenantId);
    }

    /**
     * Publishes a successfully indexed DRAFT document.
     *
     * @param documentId document UUID from the ingestion response
     * @return publication status and document identifier
     * @throws IllegalArgumentException when the document is not owned by the authenticated tenant
     * @throws IllegalStateException when the document is not indexed or cannot be published
     * @implNote Called by KnowledgeController.publish. Only indexed documents may
     *           transition to PUBLISHED; retrieval checks this status in PostgreSQL.
     */
    @Transactional
    public LifecycleResult publish(UUID documentId) {
        UUID tenantId = userContext.requireAnyRole("STORE_MANAGER", "GROUP_ADMIN").tenantId();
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
        auditService.record(
                tenantId,
                userContext.requireUser().userId(),
                "KNOWLEDGE_DOCUMENT_PUBLISHED",
                "KNOWLEDGE_DOCUMENT",
                documentId.toString(),
                java.util.Map.of("version", document.version(), "domain", document.domain())
        );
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

        UUID tenantId = userContext.requireAnyRole("STORE_MANAGER", "GROUP_ADMIN").tenantId();
        KnowledgeDocumentRow document = requireDocument(documentId, tenantId);
        if (!"PUBLISHED".equals(document.status())) {
            throw new IllegalStateException("Only PUBLISHED documents can be revoked.");
        }

        int rows = knowledgeMapper.updatePublicationStatus(
                documentId, tenantId, "REVOKED", reason.trim());
        if (rows != 1) {
            throw new IllegalStateException("Document revocation state could not be updated.");
        }
        auditService.record(
                tenantId,
                userContext.requireUser().userId(),
                "KNOWLEDGE_DOCUMENT_REVOKED",
                "KNOWLEDGE_DOCUMENT",
                documentId.toString(),
                java.util.Map.of(
                        "version", document.version(),
                        "domain", document.domain(),
                        "reason", reason.trim()
                )
        );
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
     * API response for a publication state transition.
     *
     * @param documentId affected document UUID
     * @param status resulting publication state
     */
    public record LifecycleResult(String documentId, String status) {
    }
}
