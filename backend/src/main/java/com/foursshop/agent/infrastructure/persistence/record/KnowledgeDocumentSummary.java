package com.foursshop.agent.infrastructure.persistence.record;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Tenant-scoped document row returned by the knowledge catalogue API.
 *
 * @param id document UUID
 * @param title display title
 * @param sourceName original source filename
 * @param version business document version
 * @param status publication lifecycle state: DRAFT, PUBLISHED or REVOKED
 * @param indexStatus vector indexing state: PENDING, INDEXED or FAILED
 * @param createdAt document creation timestamp
 * @param domain knowledge base business domain
 */
public record KnowledgeDocumentSummary(
        UUID id,
        String title,
        String sourceName,
        String version,
        String status,
        String indexStatus,
        OffsetDateTime createdAt,
        String domain
) {
}
