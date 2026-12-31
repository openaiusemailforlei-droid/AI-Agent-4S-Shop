package com.foursshop.agent.infrastructure.persistence.record;

import java.util.UUID;

/**
 * Authoritative PostgreSQL projection for a Milvus knowledge candidate.
 *
 * @param id published document UUID
 * @param title approved source title
 * @param sourceName original uploaded filename
 * @param version approved business document version
 * @param documentType document classification
 * @param sourceAuthority source trust category such as INTERNAL or OEM
 */
public record PublishedKnowledgeSource(
        UUID id,
        String title,
        String sourceName,
        String version,
        String documentType,
        String sourceAuthority
) {
}
