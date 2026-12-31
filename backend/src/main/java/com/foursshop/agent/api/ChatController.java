package com.foursshop.agent.api;
import com.foursshop.agent.application.ChatApplicationService;
import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
/** REST and SSE entry points for conversational requests. */
@RestController @RequestMapping("/api/v1/chat")
public class ChatController {
 private final ChatApplicationService service;
 public ChatController(ChatApplicationService service) { this.service = service; }
 @PostMapping public ChatResponse chat(@Valid @RequestBody ChatRequest request) { return service.chat(request); }
 @PostMapping(value="/stream", produces=MediaType.TEXT_EVENT_STREAM_VALUE)
 public SseEmitter stream(@Valid @RequestBody ChatRequest request) { return service.stream(request); }
}