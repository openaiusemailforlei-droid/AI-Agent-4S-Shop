package com.foursshop.agent.infrastructure.persistence.record;

import java.util.UUID;

/**
 * Knowledge document fields required for tenant-scoped publication lifecycle.
 *
 * @param id document UUID
 * @param tenantId owning tenant UUID
 * @param knowledgeBaseId parent knowledge base UUID
 * @param domain business domain
 * @param version document version label
 * @param status current publication status
 * @param indexStatus vector indexing status
 */
public record KnowledgeDocumentRow(
        UUID id,
        UUID tenantId,
        UUID knowledgeBaseId,
        String domain,
        String version,
        String status,
        String indexStatus
) {
}
