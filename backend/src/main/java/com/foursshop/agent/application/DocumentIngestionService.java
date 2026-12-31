package com.foursshop.agent.application;

import com.foursshop.agent.infrastructure.knowledge.LlamaParseClient;
import com.foursshop.agent.security.AuthenticatedUserContext;
import com.foursshop.agent.infrastructure.persistence.mapper.KnowledgeMapper;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Coordinates document parsing, PostgreSQL chunk persistence and Milvus indexing.
 *
 * <p>New documents are always created in DRAFT state. Only store managers and
 * group administrators may ingest knowledge; tenant identity comes from JWT claims.</p>
 */
@Service
public class DocumentIngestionService {

    private static final String DEFAULT_KNOWLEDGE_BASE = "DEALER-HANDBOOK";
    private static final int MAX_CHUNK_CHARACTERS = 1200;
    private static final int CHUNK_OVERLAP_CHARACTERS = 150;
    private static final String EMBEDDING_MODEL = "text-embedding-3-small";

    private final LlamaParseClient parser;
    private final AuthenticatedUserContext userContext;
    private final KnowledgeMapper knowledgeMapper;
    private final VectorStore vectorStore;
    private final AuditService auditService;

    /**
     * Creates the ingestion service with an optional Milvus vector store.
     *
     * @param parser LlamaParse REST adapter
     * @param userContext verified tenant and role context
     * @param knowledgeMapper mapper for document and chunk metadata
     * @param vectorStores optional Spring AI Milvus VectorStore provider
     * @implNote Called by Spring dependency injection at application startup.
     *           Vector indexing is optional for local development without an embedding API key.
     */
    public DocumentIngestionService(
            LlamaParseClient parser,
            AuthenticatedUserContext userContext,
            KnowledgeMapper knowledgeMapper,
            ObjectProvider<VectorStore> vectorStores,
            AuditService auditService
    ) {
        this.parser = parser;
        this.userContext = userContext;
        this.knowledgeMapper = knowledgeMapper;
        this.vectorStore = vectorStores.getIfAvailable();
        this.auditService = auditService;
    }

    /**
     * Parses and persists an uploaded document as a DRAFT knowledge document.
     *
     * @param file uploaded PDF, Word or other LlamaParse-supported file
     * @param domain business domain such as AFTER_SALES or VEHICLE
     * @param version source document version supplied by the operator
     * @return ingestion summary including document ID, chunk count and index status
     * @throws IllegalArgumentException when metadata or file input is invalid
     * @throws IllegalStateException when parsing or PostgreSQL persistence fails
     * @implNote Called by KnowledgeController.ingest. The workflow is parse ->
     *           validate -> create DRAFT metadata -> split -> persist chunks ->
     *           optionally index vectors in Milvus.
     */
    @Transactional
    public IngestionResult ingest(MultipartFile file, String domain, String version) {
        userContext.requireAnyRole("STORE_MANAGER", "GROUP_ADMIN");
        validateMetadata(file, domain, version);

        // LlamaParse extracts layout-aware Markdown before any database row is created.
        LlamaParseClient.ParsedDocument parsed = parser.parse(file);
        List<String> chunks = splitIntoChunks(parsed.markdown());
        if (chunks.isEmpty()) {
            throw new IllegalStateException("Parsed document contains no usable text.");
        }

        UUID tenantId = resolveTenantId();
        UUID knowledgeBaseId = knowledgeMapper.findKnowledgeBaseId(
                tenantId, DEFAULT_KNOWLEDGE_BASE);
        if (knowledgeBaseId == null) {
            throw new IllegalStateException("Default knowledge base is not initialized.");
        }

        UUID documentId = UUID.randomUUID();
        String checksum = sha256(parsed.markdown());

        // Document and chunks are persisted in one PostgreSQL transaction.
        int documentRows = knowledgeMapper.insertDocument(
                documentId,
                tenantId,
                knowledgeBaseId,
                safeTitle(parsed.fileName()),
                parsed.fileName(),
                version.trim(),
                checksum,
                domain.trim().toUpperCase()
        );
        if (documentRows != 1) {
            throw new IllegalStateException("Knowledge document metadata could not be saved.");
        }

        List<Document> vectorDocuments = new ArrayList<>();
        for (int chunkNo = 0; chunkNo < chunks.size(); chunkNo++) {
            UUID chunkId = UUID.randomUUID();
            String content = chunks.get(chunkNo);

            int chunkRows = knowledgeMapper.insertChunk(
                    chunkId,
                    documentId,
                    chunkNo,
                    content,
                    tenantId,
                    knowledgeBaseId,
                    domain.trim().toUpperCase(),
                    version.trim()
            );
            if (chunkRows != 1) {
                throw new IllegalStateException("Knowledge chunk could not be saved.");
            }

            // The same UUID links PostgreSQL chunk metadata to the Milvus vector record.
            vectorDocuments.add(Document.builder()
                    .id(chunkId.toString())
                    .text(content)
                    .metadata(Map.of(
                            "tenant_id", tenantId.toString(),
                            "knowledge_base_id", knowledgeBaseId.toString(),
                            "document_id", documentId.toString(),
                            "domain", domain.trim().toUpperCase(),
                            "version", version.trim(),
                            "chunk_no", chunkNo,
                            "publication_status", "DRAFT"
                    ))
                    .build());
        }

        String indexStatus = indexVectors(vectorDocuments);
        knowledgeMapper.updateIndexStatus(documentId, indexStatus,
                "INDEXED".equals(indexStatus) ? EMBEDDING_MODEL : null);

        var actor = userContext.requireUser();
        auditService.record(
                actor.tenantId(),
                actor.userId(),
                "KNOWLEDGE_DOCUMENT_INGESTED",
                "KNOWLEDGE_DOCUMENT",
                documentId.toString(),
                Map.of(
                        "domain", domain.trim().toUpperCase(),
                        "version", version.trim(),
                        "chunkCount", chunks.size(),
                        "indexStatus", indexStatus
                )
        );

        return new IngestionResult(
                documentId.toString(),
                parsed.jobId(),
                parsed.fileName(),
                chunks.size(),
                "DRAFT",
                indexStatus
        );
    }

    /**
     * Validates upload metadata before calling the parsing provider.
     *
     * @param file uploaded multipart file
     * @param domain business domain label
     * @param version source document version
     * @return no return value
     * @throws IllegalArgumentException when any required value is invalid
     * @implNote Called by ingest before the external LlamaParse request.
     */
    private void validateMetadata(MultipartFile file, String domain, String version) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded document must not be empty.");
        }
        if (!StringUtils.hasText(domain) || !domain.matches("[A-Za-z_]{2,50}")) {
            throw new IllegalArgumentException("Domain must contain 2 to 50 letters or underscores.");
        }
        if (!StringUtils.hasText(version) || version.trim().length() > 40) {
            throw new IllegalArgumentException("Document version must contain 1 to 40 characters.");
        }
    }

    /**
     * Resolves the authenticated tenant for document ingestion.
     *
     * @return authenticated tenant UUID
     * @throws IllegalStateException when demo tenant initialization is missing
     * @implNote Called by ingest after staff-role validation.
     */
    private UUID resolveTenantId() {
        return userContext.requireUser().tenantId();
    }

    /**
     * Splits Markdown into bounded chunks while retaining a small overlap.
     *
     * @param markdown complete parsed Markdown document
     * @return ordered chunk list, each bounded by the configured character limit
     * @implNote Called by ingest before PostgreSQL persistence and embedding.
     *           This is a deterministic character-based splitter; token-aware
     *           splitting will replace it for production ingestion.
     */
    private List<String> splitIntoChunks(String markdown) {
        List<String> chunks = new ArrayList<>();
        if (!StringUtils.hasText(markdown)) {
            return chunks;
        }

        String normalized = markdown.replace("\r\n", "\n").trim();
        int start = 0;
        while (start < normalized.length()) {
            int end = Math.min(start + MAX_CHUNK_CHARACTERS, normalized.length());

            // Prefer a paragraph boundary when it does not create an excessively small chunk.
            if (end < normalized.length()) {
                int paragraphBoundary = normalized.lastIndexOf("\n\n", end);
                if (paragraphBoundary > start + MAX_CHUNK_CHARACTERS / 2) {
                    end = paragraphBoundary;
                }
            }

            String chunk = normalized.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }

            if (end >= normalized.length()) {
                break;
            }
            start = Math.max(end - CHUNK_OVERLAP_CHARACTERS, start + 1);
        }
        return chunks;
    }

    /**
     * Adds chunk documents to Milvus when a vector store is configured.
     *
     * @param documents chunk payloads with tenant and source metadata
     * @return INDEXED when Milvus accepted the batch, otherwise PENDING or FAILED
     * @implNote Called by ingest after all chunk metadata has been committed in
     *           the current transaction. Vector failures are represented explicitly
     *           and do not silently mark the document as searchable.
     */
    private String indexVectors(List<Document> documents) {
        if (vectorStore == null) {
            return "PENDING";
        }
        try {
            vectorStore.add(documents);
            return "INDEXED";
        } catch (RuntimeException exception) {
            return "FAILED";
        }
    }

    /**
     * Computes a SHA-256 checksum for duplicate detection and source traceability.
     *
     * @param content parsed Markdown content
     * @return lowercase hexadecimal SHA-256 digest
     * @throws IllegalStateException when the runtime lacks SHA-256 support
     * @implNote Called by ingest before document metadata is inserted.
     */
    private String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }

    /**
     * Produces a safe non-empty display title from the original filename.
     *
     * @param fileName uploaded filename
     * @return filename without path components, or a generic fallback
     * @implNote Called by ingest when creating the document metadata row.
     */
    private String safeTitle(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return "Untitled knowledge document";
        }
        String normalized = fileName.replace("\\", "/");
        String title = normalized.substring(normalized.lastIndexOf('/') + 1);
        return title.length() > 300 ? title.substring(0, 300) : title;
    }

    /**
     * Result returned to the knowledge upload API.
     *
     * @param documentId persisted PostgreSQL document UUID
     * @param parseJobId external LlamaParse job identifier
     * @param fileName original uploaded filename
     * @param chunkCount number of persisted text chunks
     * @param publicationStatus DRAFT until an authorized publisher approves it
     * @param indexStatus INDEXED, PENDING or FAILED
     */
    public record IngestionResult(
            String documentId,
            String parseJobId,
            String fileName,
            int chunkCount,
            String publicationStatus,
            String indexStatus
    ) {
    }
}
