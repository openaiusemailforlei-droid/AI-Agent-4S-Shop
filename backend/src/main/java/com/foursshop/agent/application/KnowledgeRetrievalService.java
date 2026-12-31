package com.foursshop.agent.application;

import com.foursshop.agent.security.AuthenticatedUserContext;
import com.foursshop.agent.infrastructure.persistence.mapper.KnowledgeMapper;
import com.foursshop.agent.infrastructure.persistence.record.PublishedKnowledgeSource;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.milvus.MilvusSearchRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Tenant- and publication-aware retrieval over the Milvus knowledge index.
 *
 * <p>Milvus provides semantic candidate ranking. PostgreSQL remains authoritative
 * for publication state and effective dates, so stale vector records cannot make
 * a revoked or draft document visible to users.</p>
 */
@Service
@Transactional(readOnly = true)
public class KnowledgeRetrievalService {

    private static final String DEFAULT_KNOWLEDGE_BASE = "DEALER-HANDBOOK";
    private static final int DEFAULT_TOP_K = 5;
    private static final int MAX_TOP_K = 20;

    private final VectorStore vectorStore;
    private final AuthenticatedUserContext userContext;
    private final KnowledgeMapper knowledgeMapper;

    /**
     * Creates the retrieval service with an optional Milvus store.
     *
     * @param vectorStores optional Spring AI vector store provider
     * @param userContext verified tenant identity
     * @param knowledgeMapper knowledge base and publication-state mapper
     * @implNote Called by Spring dependency injection at application startup.
     */
    public KnowledgeRetrievalService(
            ObjectProvider<VectorStore> vectorStores,
            AuthenticatedUserContext userContext,
            KnowledgeMapper knowledgeMapper
    ) {
        this.vectorStore = vectorStores.getIfAvailable();
        this.userContext = userContext;
        this.knowledgeMapper = knowledgeMapper;
    }

    /**
     * Searches only the active tenant's knowledge base and returns published sources.
     *
     * @param query natural-language search query
     * @param requestedDomain domain filter; blank means all domains
     * @param requestedTopK desired result count
     * @return ranked source-grounded passages; empty if Milvus is unavailable or no source qualifies
     * @throws IllegalArgumentException when query or domain input is invalid
     * @implNote Called by DealershipReadTools.searchKnowledge after the model requests
     *           the knowledge_search function.
     */
    public List<KnowledgeHit> search(String query, String requestedDomain, int requestedTopK) {
        validateQuery(query);
        String domain = normalizeDomain(requestedDomain);
        if (vectorStore == null) {
            return List.of();
        }

        UUID tenantId = resolveTenantId();
        UUID knowledgeBaseId = knowledgeMapper.findKnowledgeBaseId(
                tenantId, DEFAULT_KNOWLEDGE_BASE);
        if (knowledgeBaseId == null) {
            return List.of();
        }

        int topK = normalizeTopK(requestedTopK);
        String filter = "tenant_id == \"" + tenantId + "\""
                + " && knowledge_base_id == \"" + knowledgeBaseId + "\"";
        if (domain != null) {
            filter += " && domain == \"" + domain + "\"";
        }

        // Milvus performs semantic ranking with tenant and knowledge-base isolation.
        List<Document> candidates = vectorStore.similaritySearch(
                MilvusSearchRequest.milvusBuilder()
                        .query(query.trim())
                        .topK(topK)
                        .similarityThreshold(0.55)
                        .nativeExpression(filter)
                        .build()
        );
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }

        // Verify current publication state in PostgreSQL before returning any content.
        List<UUID> candidateDocumentIds = extractDocumentIds(candidates);
        if (candidateDocumentIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, PublishedKnowledgeSource> publishedSources =
                knowledgeMapper.findPublishedSources(
                        tenantId, knowledgeBaseId, candidateDocumentIds
                ).stream().collect(Collectors.toMap(
                        PublishedKnowledgeSource::id,
                        source -> source
                ));

        List<KnowledgeHit> hits = new ArrayList<>();
        for (Document candidate : candidates) {
            Map<String, Object> metadata = candidate.getMetadata();
            UUID documentId = parseUuid(metadata.get("document_id"));
            var source = documentId == null ? null : publishedSources.get(documentId);
            if (source == null) {
                continue;
            }

            hits.add(new KnowledgeHit(
                    documentId.toString(),
                    source.title(),
                    source.sourceName(),
                    source.version(),
                    source.domain(),
                    source.sourceAuthority(),
                    candidate.getText(),
                    candidate.getScore()
            ));
        }
        List<KnowledgeHit> immutableHits = List.copyOf(hits);
        immutableHits.forEach(hit -> KnowledgeCitationContext.record(
                hit.title() + "（版本 " + hit.version() + "，文档ID " + hit.documentId() + "）"
        ));
        return immutableHits;
    }

    /**
     * Validates query length to prevent empty or excessively large vector requests.
     *
     * @param query user or model-provided question
     * @return no return value
     * @throws IllegalArgumentException when the query is blank or too long
     * @implNote Called at the start of search.
     */
    private void validateQuery(String query) {
        if (!StringUtils.hasText(query) || query.trim().length() > 1000) {
            throw new IllegalArgumentException("Knowledge query must contain 1 to 1000 characters.");
        }
    }

    /**
     * Normalizes an optional domain filter against the supported identifier format.
     *
     * @param requestedDomain requested domain
     * @return uppercase domain or null when no domain filter was supplied
     * @throws IllegalArgumentException when the domain contains unsupported characters
     * @implNote Called by search before building the Milvus expression.
     */
    private String normalizeDomain(String requestedDomain) {
        if (!StringUtils.hasText(requestedDomain)) {
            return null;
        }
        String domain = requestedDomain.trim().toUpperCase();
        if (!domain.matches("[A-Z_]{2,50}")) {
            throw new IllegalArgumentException("Knowledge domain contains invalid characters.");
        }
        return domain;
    }

    /**
     * Resolves the authenticated tenant without accepting a tenant ID from the model.
     *
     * @return authenticated tenant UUID
     * @throws IllegalStateException when the tenant is missing
     * @implNote Called by search. The tenant claim is verified by JwtAuthenticationFilter.
     */
    private UUID resolveTenantId() {
        return userContext.requireUser().tenantId();
    }

    /**
     * Bounds the requested number of vector results.
     *
     * @param requestedTopK model/request supplied limit
     * @return safe result count between 1 and 20
     * @implNote Called by search before querying Milvus.
     */
    private int normalizeTopK(int requestedTopK) {
        if (requestedTopK <= 0) {
            return DEFAULT_TOP_K;
        }
        return Math.min(requestedTopK, MAX_TOP_K);
    }

    /**
     * Extracts distinct document UUIDs from Milvus metadata.
     *
     * @param documents candidate vector documents
     * @return distinct valid document UUIDs
     * @implNote Called by search before PostgreSQL publication validation.
     */
    private List<UUID> extractDocumentIds(List<Document> documents) {
        Set<UUID> ids = new HashSet<>();
        for (Document document : documents) {
            UUID id = parseUuid(document.getMetadata().get("document_id"));
            if (id != null) {
                ids.add(id);
            }
        }
        return List.copyOf(ids);
    }

    /**
     * Parses a UUID stored in vector metadata.
     *
     * @param value metadata value
     * @return UUID or null for malformed/missing values
     * @implNote Called by extractDocumentIds and search result mapping.
     */
    private UUID parseUuid(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value.toString());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /**
     * Converts optional metadata values to strings without null leakage.
     *
     * @param value Milvus metadata value
     * @return metadata string or empty string
     * @implNote Called when mapping candidate vectors to KnowledgeHit records.
     */
    private String stringValue(Object value) {
        return value == null ? "" : value.toString();
    }

    /**
     * Source-grounded knowledge passage returned to the Agent.
     *
     * @param documentId source document UUID
     * @param content retrieved chunk text
     * @param title source document title loaded from PostgreSQL
     * @param sourceName original uploaded filename
     * @param version authoritative source document version
     * @param domain business domain from indexed metadata
     * @param sourceAuthority source trust category from PostgreSQL
     * @param content retrieved chunk text
     * @param score semantic similarity score, if supplied by the vector store
     */
    public record KnowledgeHit(
            String documentId,
            String title,
            String sourceName,
            String version,
            String domain,
            String sourceAuthority,
            String content,
            Double score
    ) {
    }
}
