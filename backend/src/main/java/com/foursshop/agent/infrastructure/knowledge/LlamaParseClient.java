package com.foursshop.agent.infrastructure.knowledge;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;
import java.time.Duration;
/** Adapter for LlamaParse REST API v2. Parse jobs are polled until a terminal state. */
@Component
public class LlamaParseClient {
 private final RestClient client;
 private final String apiKey;
 public LlamaParseClient(RestClient.Builder builder,@Value("${llama.parse.base-url:https://api.cloud.llamaindex.ai}") String baseUrl,@Value("${llama.parse.api-key:}") String apiKey) {
  this.client=builder.baseUrl(baseUrl).build(); this.apiKey=apiKey;
 }
 public ParsedDocument parse(MultipartFile file) {
  if(!StringUtils.hasText(apiKey)) throw new IllegalStateException("LLAMA_CLOUD_API_KEY is not configured");
  if(file==null||file.isEmpty()) throw new IllegalArgumentException("Uploaded document is empty");
  MultipartBodyBuilder multipart=new MultipartBodyBuilder();
  multipart.part("file",file.getResource()).filename(file.getOriginalFilename());
  multipart.part("configuration","{\"tier\":\"agentic\",\"version\":\"latest\"}");
  JsonNode created=client.post().uri("/api/v2/parse/upload").header(HttpHeaders.AUTHORIZATION,"Bearer "+apiKey)
    .contentType(MediaType.MULTIPART_FORM_DATA).body(multipart.build()).retrieve().body(JsonNode.class);
  String jobId=created==null?"":created.path("id").asText();
  if(!StringUtils.hasText(jobId)) throw new IllegalStateException("LlamaParse did not return a job id");
  for(int attempt=0;attempt<90;attempt++) {
   JsonNode result=client.get().uri("/api/v2/parse/{jobId}?expand=markdown",jobId).header(HttpHeaders.AUTHORIZATION,"Bearer "+apiKey).retrieve().body(JsonNode.class);
   String status=result==null?"":result.path("job").path("status").asText();
   if("COMPLETED".equalsIgnoreCase(status)) return new ParsedDocument(jobId,file.getOriginalFilename(),extractMarkdown(result));
   if("FAILED".equalsIgnoreCase(status)||"CANCELLED".equalsIgnoreCase(status)) throw new IllegalStateException("LlamaParse job "+status+": "+result.path("job").path("error_message").asText());
   try { Thread.sleep(Duration.ofSeconds(2)); } catch(InterruptedException ex) { Thread.currentThread().interrupt(); throw new IllegalStateException("Interrupted while waiting for LlamaParse",ex); }
  }
  throw new IllegalStateException("LlamaParse job timed out: "+jobId);
 }
 private String extractMarkdown(JsonNode result) {
  StringBuilder text=new StringBuilder();
  for(JsonNode page:result.path("markdown").path("pages")) { if(!text.isEmpty()) text.append("\n\n"); text.append(page.path("markdown").asText("")); }
  if(text.isEmpty()) throw new IllegalStateException("LlamaParse completed without markdown output");
  return text.toString();
 }
 public record ParsedDocument(String jobId,String fileName,String markdown) {}
}