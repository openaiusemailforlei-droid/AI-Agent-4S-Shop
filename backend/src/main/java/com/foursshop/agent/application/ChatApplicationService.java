package com.foursshop.agent.application;
import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import com.foursshop.agent.domain.agent.AgentOrchestrator;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.io.IOException;
import java.util.concurrent.Executor;
/** Coordinates a chat use case and emits durable task results to the browser. */
@Service
public class ChatApplicationService {
 private final AgentOrchestrator orchestrator; private final Executor agentExecutor;
 public ChatApplicationService(AgentOrchestrator orchestrator, Executor agentExecutor) { this.orchestrator=orchestrator; this.agentExecutor=agentExecutor; }
 public ChatResponse chat(ChatRequest request) { return orchestrator.run(request); }
 public SseEmitter stream(ChatRequest request) {
  SseEmitter emitter=new SseEmitter(120_000L);
  agentExecutor.execute(() -> { try { ChatResponse result=orchestrator.run(request); emitter.send(SseEmitter.event().name("task").data(result)); emitter.send(SseEmitter.event().name("done").data("[DONE]")); emitter.complete(); }
   catch(Exception ex) { try { emitter.send(SseEmitter.event().name("error").data("The request could not be completed.")); } catch(IOException ignored) { /* client disconnected */ } emitter.completeWithError(ex); } });
  return emitter;
 }
}