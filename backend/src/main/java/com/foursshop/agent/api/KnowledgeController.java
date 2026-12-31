package com.foursshop.agent.api;
import com.foursshop.agent.infrastructure.knowledge.LlamaParseClient;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
/** Knowledge document parsing endpoint. Indexing and publishing are separate governed operations. */
@RestController
@RequestMapping("/api/v1/knowledge")
public class KnowledgeController {
 private final LlamaParseClient parser;
 public KnowledgeController(LlamaParseClient parser) { this.parser=parser; }
 @PostMapping(value="/parse",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
 public ParseResponse parse(@RequestPart("file") @NotNull MultipartFile file) {
  LlamaParseClient.ParsedDocument parsed=parser.parse(file);
  return new ParseResponse(parsed.jobId(),parsed.fileName(),parsed.markdown());
 }
 public record ParseResponse(String jobId,String fileName,String markdown) {}
}