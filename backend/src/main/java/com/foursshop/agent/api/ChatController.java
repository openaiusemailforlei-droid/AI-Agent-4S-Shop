package com.foursshop.agent.api;

import com.foursshop.agent.application.ChatApplicationService;
import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * HTTP entry point for synchronous and Server-Sent Events chat requests.
 *
 * <p>Controller methods only validate and delegate. Business orchestration
 * belongs to ChatApplicationService and the LangGraph4j domain workflow.</p>
 */
@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {

    private final ChatApplicationService service;

    /**
     * Creates the controller with its application-layer dependency.
     *
     * @param service chat use-case service
     * @implNote Called by Spring MVC dependency injection at application startup.
     */
    public ChatController(ChatApplicationService service) {
        this.service = service;
    }

    /**
     * Handles one synchronous chat request.
     *
     * @param request JSON body containing sessionId, message and optional context
     * @return structured response produced by the Agent workflow
     * @implNote Called by Spring MVC for POST /api/v1/chat; delegates to
     *           {@code ChatApplicationService.chat}.
     */
    @PostMapping
    public ChatResponse chat(@Valid @RequestBody ChatRequest request) {
        return service.chat(request);
    }

    /**
     * Handles a chat request using Server-Sent Events.
     *
     * @param request JSON body containing sessionId, message and optional context
     * @return emitter used to publish task, done or error events
     * @implNote Called by Spring MVC for POST /api/v1/chat/stream; delegates to
     *           {@code ChatApplicationService.stream}.
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody ChatRequest request) {
        return service.stream(request);
    }
}
