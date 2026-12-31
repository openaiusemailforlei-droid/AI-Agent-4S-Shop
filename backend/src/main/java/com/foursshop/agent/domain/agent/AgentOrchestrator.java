package com.foursshop.agent.domain.agent;
import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
/** Single Agent graph. Mutating business tools are intentionally gated until confirmation and IAM are added. */
@Component
public class AgentOrchestrator {
 private final StateGraph<AgentState> graph;
 public AgentOrchestrator() throws GraphStateException {
  graph=new StateGraph<>(AgentState::new)
   .addNode("understand",(state,config)->CompletableFuture.completedFuture(Map.of(AgentState.INTENT,classify(state.text(AgentState.USER_MESSAGE)))))
   .addNode("policy",(state,config)->CompletableFuture.completedFuture(Map.of("policyStatus","READ_ONLY")))
   .addNode("respond",(state,config)->CompletableFuture.completedFuture(Map.of(AgentState.ANSWER,"我已收到您的需求。目前识别到的业务类型是："+state.text(AgentState.INTENT)+"。请补充车辆型号、VIN/车牌或希望办理的服务，我将继续协助您。")))
   .addEdge(START,"understand").addEdge("understand","policy").addEdge("policy","respond").addEdge("respond",END);
 }
 public ChatResponse run(ChatRequest request) {
  try { AgentState state=graph.compile().invoke(Map.of(AgentState.USER_MESSAGE,request.message(),AgentState.SESSION_ID,request.sessionId())).get();
   return new ChatResponse(request.sessionId(),UUID.randomUUID().toString(),"COMPLETED",state.text(AgentState.ANSWER),state.text(AgentState.INTENT),java.util.List.of());
  } catch(Exception ex) { throw new IllegalStateException("Agent workflow execution failed",ex); }
 }
 private String classify(String message) {
  String text=message.toLowerCase();
  if(text.contains("保养")||text.contains("维修")||text.contains("故障")) return "AFTER_SALES";
  if(text.contains("试驾")||text.contains("车型")||text.contains("报价")||text.contains("买车")) return "SALES";
  if(text.contains("配件")||text.contains("零件")) return "PARTS";
  return "GENERAL";
 }
}