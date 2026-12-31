package com.foursshop.agent.infrastructure.persistence.record;

import java.util.UUID;

/**
 * Authoritative PostgreSQL projection for a Milvus knowledge candidate.
 *
 * @param id published document UUID
 * @param title approved source title
 * @param sourceName original uploaded filename
 * @param domain business domain loaded from the owning knowledge base
 * @param version approved business document version
 * @param documentType document classification
 * @param sourceAuthority source trust category such as INTERNAL or OEM
 */
public record PublishedKnowledgeSource(
        UUID id,
        String title,
        String sourceName,
        String domain,
        String version,
        String documentType,
        String sourceAuthority
) {
}
