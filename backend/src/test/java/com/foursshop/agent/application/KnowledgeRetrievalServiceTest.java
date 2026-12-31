package com.foursshop.agent.application;

import com.foursshop.agent.infrastructure.persistence.mapper.KnowledgeMapper;
import com.foursshop.agent.infrastructure.persistence.record.PublishedKnowledgeSource;
import com.foursshop.agent.security.AuthenticatedUser;
import com.foursshop.agent.security.AuthenticatedUserContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for tenant isolation and publication validation in knowledge retrieval.
 *
 * <p>These tests verify that vector metadata is treated as an untrusted candidate
 * and that PostgreSQL receives the authenticated tenant and knowledge-base IDs.</p>
 */
class KnowledgeRetrievalServiceTest {

    private KnowledgeMapper knowledgeMapper;
    private AuthenticatedUserContext userContext;
    private VectorStore vectorStore;
    private AuthenticatedUser authenticatedUser;
    private UUID knowledgeBaseId;
    private KnowledgeRetrievalService service;

    /**
     * Creates mocked external dependencies and a verified demo principal.
     *
     * @return no return value
     * @implNote Called by JUnit before each test method.
     */
    @BeforeEach
    void setUp() {
        knowledgeMapper = mock(KnowledgeMapper.class);
        userContext = mock(AuthenticatedUserContext.class);
        vectorStore = mock(VectorStore.class);
        ObjectProvider<VectorStore> vectorStoreProvider = mock(ObjectProvider.class);

        authenticatedUser = new AuthenticatedUser(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "demo.user",
                "Demo User",
                List.of("SERVICE_ADVISOR")
        );
        knowledgeBaseId = UUID.randomUUID();

        when(vectorStoreProvider.getIfAvailable()).thenReturn(vectorStore);
        when(userContext.requireUser()).thenReturn(authenticatedUser);
        when(knowledgeMapper.findKnowledgeBaseId(
                authenticatedUser.tenantId(), "DEALER-HANDBOOK"))
                .thenReturn(knowledgeBaseId);

        service = new KnowledgeRetrievalService(
                vectorStoreProvider, userContext, knowledgeMapper);
    }

    /**
     * Ensures a vector candidate is returned only after tenant-scoped SQL validation.
     *
     * @return no return value
     * @implNote Invoked by JUnit. Verifies the tenant and knowledge-base IDs
     *           are supplied to the authoritative PostgreSQL publication query.
     */
    @Test
    void searchShouldValidateCandidateAgainstAuthenticatedTenant() {
        UUID documentId = UUID.randomUUID();
        Document candidate = Document.builder()
                .id("chunk-1")
                .text("The vehicle maintenance procedure.")
                .metadata(Map.of(
                        "document_id", documentId.toString(),
                        "tenant_id", authenticatedUser.tenantId().toString(),
                        "knowledge_base_id", knowledgeBaseId.toString(),
                        "version", "metadata-version-is-not-authoritative",
                        "domain", "AFTER_SALES"
                ))
                .build();

        when(vectorStore.similaritySearch(
                org.mockito.ArgumentMatchers.any(
                        org.springframework.ai.vectorstore.SearchRequest.class)))
                .thenReturn(List.of(candidate));
        when(knowledgeMapper.findPublishedSources(
                authenticatedUser.tenantId(), knowledgeBaseId, List.of(documentId)))
                .thenReturn(List.of(new PublishedKnowledgeSource(
                        documentId,
                        "Official Maintenance Manual",
                        "maintenance-manual.pdf",
                        "AFTER_SALES",
                        "2026.1",
                        "PARSED_DOCUMENT",
                        "INTERNAL"
                )));

        List<KnowledgeRetrievalService.KnowledgeHit> result =
                service.search("maintenance procedure", "AFTER_SALES", 5);

        assertEquals(1, result.size());
        assertEquals("Official Maintenance Manual", result.getFirst().title());
        assertEquals("2026.1", result.getFirst().version());
        assertEquals(
                List.of("Official Maintenance Manual（版本 2026.1，文档ID " + documentId + "）"),
                KnowledgeCitationContext.consume()
        );
        verify(knowledgeMapper).findPublishedSources(
                authenticatedUser.tenantId(), knowledgeBaseId, List.of(documentId));
    }

    /**
     * Rejects malformed domain identifiers before querying Milvus or PostgreSQL.
     *
     * @return no return value
     * @implNote Invoked by JUnit to exercise retrieval input validation.
     */
    @Test
    void searchShouldRejectInvalidDomain() {
        assertThrows(IllegalArgumentException.class,
                () -> service.search("maintenance", "AFTER_SALES OR 1=1", 5));
    }

    /**
     * Returns no results when PostgreSQL does not approve any candidate document.
     *
     * @return no return value
     * @implNote Invoked by JUnit to ensure draft or revoked content cannot leak
     *           even when Milvus returns a semantically similar vector.
     */
    @Test
    void searchShouldHideDraftOrRevokedCandidates() {
        UUID documentId = UUID.randomUUID();
        Document candidate = Document.builder()
                .id("chunk-2")
                .text("Draft technical procedure.")
                .metadata(Map.of("document_id", documentId.toString()))
                .build();

        when(vectorStore.similaritySearch(
                org.mockito.ArgumentMatchers.any(
                        org.springframework.ai.vectorstore.SearchRequest.class)))
                .thenReturn(List.of(candidate));
        when(knowledgeMapper.findPublishedSources(
                authenticatedUser.tenantId(), knowledgeBaseId, List.of(documentId)))
                .thenReturn(List.of());

        assertEquals(0, service.search("technical procedure", null, 5).size());
        verify(knowledgeMapper).findPublishedSources(
                authenticatedUser.tenantId(), knowledgeBaseId, List.of(documentId));
    }
}
