package com.foursshop.agent.api;

import com.foursshop.agent.application.DocumentIngestionService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * HTTP endpoints for parsing and ingesting knowledge documents.
 */
@RestController
@RequestMapping("/api/v1/knowledge")
public class KnowledgeController {

    private final DocumentIngestionService ingestionService;

    /**
     * Creates the controller.
     *
     * @param ingestionService application service for parse and ingestion workflow
     * @implNote Called by Spring dependency injection at application startup.
     */
    public KnowledgeController(DocumentIngestionService ingestionService) {
        this.ingestionService = ingestionService;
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
            @RequestPart("file") @NotNull MultipartFile file,
            @RequestParam("domain") @NotBlank @Size(max = 50) String domain,
            @RequestParam("version") @NotBlank @Size(max = 40) String version
    ) {
        return ingestionService.ingest(file, domain, version);
    }
}
