package com.foursshop.agent.api;

import com.foursshop.agent.application.DocumentIngestionService;
import com.foursshop.agent.application.KnowledgeLifecycleService;
import com.foursshop.agent.infrastructure.persistence.record.KnowledgeDocumentSummary;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/**
 * HTTP endpoints for parsing, ingesting and governing knowledge documents.
 */
@RestController
@Validated
@RequestMapping("/api/v1/knowledge")
public class KnowledgeController {

    private final DocumentIngestionService ingestionService;
    private final KnowledgeLifecycleService lifecycleService;

    /**
     * Creates the controller with ingestion and lifecycle use cases.
     *
     * @param ingestionService document parsing and chunk-ingestion service
     * @param lifecycleService publication and revocation service
     * @implNote Called by Spring dependency injection at application startup.
     */
    public KnowledgeController(
            DocumentIngestionService ingestionService,
            KnowledgeLifecycleService lifecycleService
    ) {
        this.ingestionService = ingestionService;
        this.lifecycleService = lifecycleService;
    }

    /**
     * Lists knowledge documents visible to the authenticated dealership user.
     *
     * @return tenant-scoped document summaries
     * @implNote Called by Spring MVC for GET /api/v1/knowledge.
     *           Delegates to KnowledgeLifecycleService.list.
     */
    @GetMapping
    public List<KnowledgeDocumentSummary> list() {
        return lifecycleService.list();
    }

    /**
     * Parses an uploaded file and persists a DRAFT document with text chunks.
     *
     * @param file uploaded document
     * @param domain business domain label, for example AFTER_SALES
     * @param version document version label, for example 2026.1
     * @return ingestion summary with document ID, chunk count and vector-index status
     * @implNote Called by Spring MVC for POST /api/v1/knowledge/ingest.
     *           Delegates to DocumentIngestionService.ingest.
     */
    @PostMapping(value = "/ingest", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DocumentIngestionService.IngestionResult ingest(
            @Valid @RequestPart("file") @NotNull MultipartFile file,
            @RequestParam("domain") @NotBlank @Size(max = 50) String domain,
            @RequestParam("version") @NotBlank @Size(max = 40) String version
    ) {
        return ingestionService.ingest(file, domain, version);
    }

    /**
     * Publishes an indexed document for retrieval.
     *
     * @param documentId document UUID
     * @return lifecycle result
     * @implNote Called by Spring MVC for POST /api/v1/knowledge/{documentId}/publish.
     *           Delegates to KnowledgeLifecycleService.publish.
     */
    @PostMapping("/{documentId}/publish")
    public KnowledgeLifecycleService.LifecycleResult publish(@PathVariable UUID documentId) {
        return lifecycleService.publish(documentId);
    }

    /**
     * Revokes a previously published document.
     *
     * @param documentId document UUID
     * @param reason operator-provided revocation reason
     * @return lifecycle result
     * @implNote Called by Spring MVC for POST /api/v1/knowledge/{documentId}/revoke.
     *           Delegates to KnowledgeLifecycleService.revoke.
     */
    @PostMapping("/{documentId}/revoke")
    public KnowledgeLifecycleService.LifecycleResult revoke(
            @PathVariable UUID documentId,
            @RequestParam("reason") @NotBlank @Size(max = 500) String reason
    ) {
        return lifecycleService.revoke(documentId, reason);
    }
}
