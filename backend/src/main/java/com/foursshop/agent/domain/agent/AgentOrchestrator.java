package com.foursshop.agent.domain.agent;
import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
/** Single Agent graph: deterministic intent guardrails followed by optional LLM response synthesis. */
@Component
public class AgentOrchestrator {
 private final StateGraph<AgentState> graph;
 public AgentOrchestrator(ObjectProvider<ChatClient> chatClients) throws GraphStateException {
  ChatClient chatClient=chatClients.getIfAvailable();
  graph=new StateGraph<>(AgentState::new)
   .addNode("understand",(state,config)->CompletableFuture.completedFuture(Map.of(AgentState.INTENT,classify(state.text(AgentState.USER_MESSAGE)))))
   .addNode("policy",(state,config)->CompletableFuture.completedFuture(Map.of("policyStatus","READ_ONLY")))
   .addNode("respond",(state,config)->CompletableFuture.completedFuture(Map.of(AgentState.ANSWER,composeAnswer(chatClient,state))))
   .addEdge(START,"understand").addEdge("understand","policy").addEdge("policy","respond").addEdge("respond",END);
 }
 public ChatResponse run(ChatRequest request) {
  try { AgentState state=graph.compile().invoke(Map.of(AgentState.USER_MESSAGE,request.message(),AgentState.SESSION_ID,request.sessionId())).get();
   return new ChatResponse(request.sessionId(),UUID.randomUUID().toString(),"COMPLETED",state.text(AgentState.ANSWER),state.text(AgentState.INTENT),java.util.List.of());
  } catch(Exception ex) { throw new IllegalStateException("Agent workflow execution failed",ex); }
 }
 private String composeAnswer(ChatClient client,AgentState state) {
  if(client==null) return "我已收到您的需求。目前识别到的业务类型是："+state.text(AgentState.INTENT)+"。请补充车辆型号、VIN/车牌或希望办理的服务，我将继续协助您。";
  try { return client.prompt().system("你是专业的汽车4S店售前售后服务顾问。先澄清必要信息，不得编造库存、价格、预约时段、维修结论或业务记录。未经用户明确确认，不得声称已创建预约或修改订单。当前系统尚未开放写操作工具。回答使用中文，简洁并明确标注需要补充的信息。")
    .user("业务分类："+state.text(AgentState.INTENT)+"\n客户问题："+state.text(AgentState.USER_MESSAGE)).call().content();
  } catch(RuntimeException ex) { return "智能服务暂时无法连接模型服务。已识别您的需求类型："+state.text(AgentState.INTENT)+"，请稍后重试或联系服务顾问。"; }
 }
 private String classify(String message) {
  String text=message.toLowerCase();
  if(text.contains("保养")||text.contains("维修")||text.contains("故障")) return "AFTER_SALES";
  if(text.contains("试驾")||text.contains("车型")||text.contains("报价")||text.contains("买车")) return "SALES";
  if(text.contains("配件")||text.contains("零件")) return "PARTS";
  return "GENERAL";
 }
}