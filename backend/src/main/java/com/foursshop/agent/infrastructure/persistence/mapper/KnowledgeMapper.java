package com.foursshop.agent.infrastructure.persistence.mapper;

import com.foursshop.agent.infrastructure.persistence.record.KnowledgeChunkRow;
import com.foursshop.agent.infrastructure.persistence.record.KnowledgeDocumentSummary;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.UUID;

/**
 * MyBatis mapper for knowledge base, document and chunk metadata.
 *
 * <p>All statements are defined in KnowledgeMapper.xml. Vector payloads are
 * stored separately in Milvus and referenced by the same chunk UUID.</p>
 */
@Mapper
public interface KnowledgeMapper {

    /**
     * Resolves a knowledge base by tenant and business code.
     *
     * @param tenantId owning tenant UUID
     * @param knowledgeBaseCode knowledge base code
     * @return knowledge base UUID, or null when not found
     * @implNote Called by DocumentIngestionService before document creation.
     */
    UUID findKnowledgeBaseId(
            @Param("tenantId") UUID tenantId,
            @Param("knowledgeBaseCode") String knowledgeBaseCode
    );

    /**
     * Inserts document metadata as a DRAFT document.
     *
     * @param documentId generated document UUID
     * @param tenantId owning tenant UUID
     * @param knowledgeBaseId target knowledge base UUID
     * @param title display title
     * @param sourceName original uploaded filename
     * @param version business document version
     * @param checksum SHA-256 checksum of parsed Markdown
     * @param domain business domain metadata
     * @return number of inserted rows
     * @implNote Called by DocumentIngestionService after parsing and validation.
     */
    int insertDocument(
            @Param("documentId") UUID documentId,
            @Param("tenantId") UUID tenantId,
            @Param("knowledgeBaseId") UUID knowledgeBaseId,
            @Param("title") String title,
            @Param("sourceName") String sourceName,
            @Param("version") String version,
            @Param("checksum") String checksum,
            @Param("domain") String domain
    );

    /**
     * Persists one text chunk and its searchable metadata.
     *
     * @param chunkId generated chunk UUID shared with Milvus
     * @param documentId parent document UUID
     * @param chunkNo chunk sequence number
     * @param content chunk text
     * @param tenantId owning tenant UUID
     * @param knowledgeBaseId knowledge base UUID
     * @param domain business domain
     * @param version source document version
     * @return number of inserted rows
     * @implNote Called once per text segment by DocumentIngestionService.
     */
    int insertChunk(
            @Param("chunkId") UUID chunkId,
            @Param("documentId") UUID documentId,
            @Param("chunkNo") int chunkNo,
            @Param("content") String content,
            @Param("tenantId") UUID tenantId,
            @Param("knowledgeBaseId") UUID knowledgeBaseId,
            @Param("domain") String domain,
            @Param("version") String version
    );

    /**
     * Updates the vector-indexing status for a document.
     *
     * @param documentId document UUID
     * @param indexStatus PENDING, INDEXED or FAILED
     * @param embeddingModel embedding model identifier, if indexed
     * @return number of updated rows
     * @implNote Called by DocumentIngestionService after vector indexing completes.
     */
    int updateIndexStatus(
            @Param("documentId") UUID documentId,
            @Param("indexStatus") String indexStatus,
            @Param("embeddingModel") String embeddingModel
    );

    /**
     * Loads all persisted chunks belonging to a document.
     *
     * @param documentId parent document UUID
     * @return ordered chunk records
     * @implNote Called by future publish/revoke/re-index operations.
     */
    List<KnowledgeChunkRow> findChunksByDocumentId(@Param("documentId") UUID documentId);

    /**
     * Finds a document only when it belongs to the supplied tenant.
     *
     * @param documentId document UUID
     * @param tenantId owning tenant UUID
     * @return lifecycle projection, or null when the document is not owned by the tenant
     * @implNote Called by KnowledgeLifecycleService before publish or revoke.
     */
    com.foursshop.agent.infrastructure.persistence.record.KnowledgeDocumentRow findDocumentForLifecycle(
            @Param("documentId") UUID documentId,
            @Param("tenantId") UUID tenantId
    );

    /**
     * Changes a document publication state within its owning tenant.
     *
     * @param documentId document UUID
     * @param tenantId owning tenant UUID
     * @param status PUBLISHED or REVOKED
     * @param reason optional revocation reason
     * @return number of updated rows
     * @implNote Called by KnowledgeLifecycleService after lifecycle validation.
     */
    int updatePublicationStatus(
            @Param("documentId") UUID documentId,
            @Param("tenantId") UUID tenantId,
            @Param("status") String status,
            @Param("reason") String reason
    );

    /**
     * Lists knowledge documents visible to the authenticated tenant.
     *
     * @param tenantId authenticated tenant UUID
     * @return document summaries ordered newest first
     * @implNote Called by KnowledgeLifecycleService.list before returning the
     *           knowledge catalogue to an authenticated dealership user.
     */
    List<KnowledgeDocumentSummary> findDocumentsForTenant(@Param("tenantId") UUID tenantId);

    /**
     * Resolves which vector-search document IDs are currently published and effective.
     *
     * @param documentIds candidate document UUIDs returned by Milvus
     * @return IDs whose database publication status and effective dates allow retrieval
     * @implNote Called by KnowledgeRetrievalService after vector similarity search.
     */
    List<com.foursshop.agent.infrastructure.persistence.record.PublishedKnowledgeSource>
    findPublishedSources(
            @Param("tenantId") UUID tenantId,
            @Param("knowledgeBaseId") UUID knowledgeBaseId,
            @Param("documentIds") List<UUID> documentIds
    );
}
