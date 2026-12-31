package com.foursshop.agent.application;
import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import com.foursshop.agent.domain.agent.AgentOrchestrator;
import com.foursshop.agent.infrastructure.memory.ConversationMemoryService;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.io.IOException;
import java.util.concurrent.Executor;
/** Application boundary for chat; Redis keeps only a bounded recent context window. */
@Service
public class ChatApplicationService {
 private final AgentOrchestrator orchestrator; private final Executor agentExecutor; private final ConversationMemoryService memory;
 public ChatApplicationService(AgentOrchestrator orchestrator,Executor agentExecutor,ConversationMemoryService memory) { this.orchestrator=orchestrator; this.agentExecutor=agentExecutor; this.memory=memory; }
 public ChatResponse chat(ChatRequest request) { appendSafely(request.sessionId(),"USER",request.message()); ChatResponse response=orchestrator.run(request); appendSafely(request.sessionId(),"ASSISTANT",response.answer()); return response; }
 public SseEmitter stream(ChatRequest request) {
  SseEmitter emitter=new SseEmitter(120_000L);
  agentExecutor.execute(()->{try { ChatResponse result=chat(request); emitter.send(SseEmitter.event().name("task").data(result)); emitter.send(SseEmitter.event().name("done").data("[DONE]")); emitter.complete(); }
   catch(Exception ex) { try { emitter.send(SseEmitter.event().name("error").data("The request could not be completed.")); } catch(IOException ignored) { /* client disconnected */ } emitter.completeWithError(ex); }});
  return emitter;
 }
 private void appendSafely(String sessionId,String role,String content) { try { memory.append(sessionId,role,content); } catch(RuntimeException ignored) { /* Redis is a cache; its outage must not lose the chat request. */ } }
}