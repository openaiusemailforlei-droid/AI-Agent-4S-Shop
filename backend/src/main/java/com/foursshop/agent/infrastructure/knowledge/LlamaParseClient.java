package com.foursshop.agent.infrastructure.knowledge;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;

/**
 * Infrastructure adapter for the LlamaParse REST API v2.
 *
 * <p>This class owns HTTP communication only. It does not persist documents,
 * split text into chunks, publish knowledge or decide which tenant may ingest
 * a file. Those responsibilities belong to DocumentIngestionService.</p>
 */
@Component
public class LlamaParseClient {

    private static final int MAX_POLL_ATTEMPTS = 90;
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(2);

    private final RestClient client;
    private final String apiKey;

    /**
     * Creates an HTTP client bound to the configured LlamaParse endpoint.
     *
     * @param builder Spring-managed RestClient builder
     * @param baseUrl LlamaParse API base URL; defaults to the official cloud endpoint
     * @param apiKey secret API key injected from LLAMA_CLOUD_API_KEY
     * @implNote Called by Spring dependency injection at application startup.
     *           The API key remains on the backend and is never returned to React.
     */
    public LlamaParseClient(
            RestClient.Builder builder,
            @Value("${llama.parse.base-url:https://api.cloud.llamaindex.ai}") String baseUrl,
            @Value("${llama.parse.api-key:}") String apiKey
    ) {
        this.client = builder.baseUrl(baseUrl).build();
        this.apiKey = apiKey;
    }

    /**
     * Uploads a document to LlamaParse and waits for its Markdown result.
     *
     * @param file uploaded multipart file received by KnowledgeController
     * @return parsed document containing provider job ID, original filename and Markdown
     * @throws IllegalArgumentException when the upload is null or empty
     * @throws IllegalStateException when the API key is missing, parsing fails or times out
     * @implNote Called by DocumentIngestionService.ingest before chunking and persistence.
     *           The caller is responsible for tenant authorization and metadata validation.
     */
    public ParsedDocument parse(MultipartFile file) {
        validateUpload(file);
        requireApiKey();

        String jobId = submitParseJob(file);
        JsonNode completedJob = awaitCompletion(jobId);

        return new ParsedDocument(
                jobId,
                file.getOriginalFilename(),
                extractMarkdown(completedJob)
        );
    }

    /**
     * Validates that a real file was supplied.
     *
     * @param file multipart upload from the HTTP request
     * @return no return value
     * @throws IllegalArgumentException when file is null or has zero bytes
     * @implNote Called by parse before any outbound HTTP request is made.
     */
    private void validateUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded document is empty.");
        }
    }

    /**
     * Ensures the server-side LlamaParse credential is configured.
     *
     * @return no return value
     * @throws IllegalStateException when LLAMA_CLOUD_API_KEY is missing
     * @implNote Called by parse before submitting the document to the provider.
     */
    private void requireApiKey() {
        if (!StringUtils.hasText(apiKey)) {
            throw new IllegalStateException("LLAMA_CLOUD_API_KEY is not configured.");
        }
    }

    /**
     * Sends the multipart document to LlamaParse and extracts the asynchronous job ID.
     *
     * @param file document content and original filename
     * @return provider-generated parse job identifier
     * @throws IllegalStateException when the provider response omits its job ID
     * @implNote Called by parse. The returned ID is passed to awaitCompletion.
     */
    private String submitParseJob(MultipartFile file) {
        MultipartBodyBuilder multipart = new MultipartBodyBuilder();
        multipart.part("file", file.getResource())
                .filename(file.getOriginalFilename());
        multipart.part("configuration",
                "{\"tier\":\"agentic\",\"version\":\"latest\"}");

        JsonNode created = client.post()
                .uri("/api/v2/parse/upload")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(multipart.build())
                .retrieve()
                .body(JsonNode.class);

        String jobId = created == null ? "" : created.path("id").asText();
        if (!StringUtils.hasText(jobId)) {
            throw new IllegalStateException("LlamaParse did not return a job ID.");
        }
        return jobId;
    }

    /**
     * Polls the provider until the job completes or reaches a terminal failure.
     *
     * @param jobId provider-generated parse job identifier
     * @return completed provider response including expanded Markdown pages
     * @throws IllegalStateException when parsing fails, is cancelled or times out
     * @implNote Called by parse after submitParseJob. Polling is bounded to
     *           MAX_POLL_ATTEMPTS and uses POLL_INTERVAL between requests.
     */
    private JsonNode awaitCompletion(String jobId) {
        for (int attempt = 0; attempt < MAX_POLL_ATTEMPTS; attempt++) {
            JsonNode result = client.get()
                    .uri("/api/v2/parse/{jobId}?expand=markdown", jobId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .retrieve()
                    .body(JsonNode.class);

            String status = result == null
                    ? ""
                    : result.path("job").path("status").asText();

            if ("COMPLETED".equalsIgnoreCase(status)) {
                return result;
            }
            if ("FAILED".equalsIgnoreCase(status) || "CANCELLED".equalsIgnoreCase(status)) {
                String reason = result == null
                        ? "No provider error detail was returned."
                        : result.path("job").path("error_message").asText();
                throw new IllegalStateException("LlamaParse job " + status + ": " + reason);
            }

            pauseBeforeNextPoll();
        }

        throw new IllegalStateException("LlamaParse job timed out: " + jobId);
    }

    /**
     * Waits for the next polling interval while preserving thread interruption.
     *
     * @return no return value
     * @throws IllegalStateException when the current thread is interrupted
     * @implNote Called by awaitCompletion after each non-terminal provider response.
     */
    private void pauseBeforeNextPoll() {
        try {
            Thread.sleep(POLL_INTERVAL.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "Interrupted while waiting for LlamaParse.", exception);
        }
    }

    /**
     * Combines Markdown content from all parsed pages in their original order.
     *
     * @param result completed LlamaParse job response
     * @return full document Markdown with page boundaries separated by blank lines
     * @throws IllegalStateException when no Markdown text is returned
     * @implNote Called by parse after awaitCompletion confirms the COMPLETED state.
     */
    private String extractMarkdown(JsonNode result) {
        StringBuilder markdown = new StringBuilder();
        for (JsonNode page : result.path("markdown").path("pages")) {
            if (!markdown.isEmpty()) {
                markdown.append("\n\n");
            }
            markdown.append(page.path("markdown").asText(""));
        }

        if (markdown.isEmpty()) {
            throw new IllegalStateException(
                    "LlamaParse completed without Markdown output.");
        }
        return markdown.toString();
    }

    /**
     * Immutable output contract returned to the document-ingestion application service.
     *
     * @param jobId LlamaParse asynchronous job identifier
     * @param fileName original uploaded filename
     * @param markdown complete parsed Markdown content
     */
    public record ParsedDocument(String jobId, String fileName, String markdown) {
    }
}
