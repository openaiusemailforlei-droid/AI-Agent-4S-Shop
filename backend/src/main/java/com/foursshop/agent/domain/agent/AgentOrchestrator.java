package com.foursshop.agent.domain.agent;
import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import com.foursshop.agent.domain.skill.SkillDefinition;
import com.foursshop.agent.domain.skill.SkillRegistry;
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
/** Single Agent graph with progressive Skill discovery and optional Spring AI synthesis. */
@Component
public class AgentOrchestrator {
 private final StateGraph<AgentState> graph;
 public AgentOrchestrator(ObjectProvider<ChatClient> chatClients,SkillRegistry skillRegistry) throws GraphStateException {
  ChatClient chatClient=chatClients.getIfAvailable();
  graph=new StateGraph<>(AgentState::new)
   .addNode("understand",(state,config)->{
    SkillDefinition skill=skillRegistry.resolve(state.text(AgentState.USER_MESSAGE)).orElse(null);
    String domain=skill==null?"GENERAL":skill.domain();
    return CompletableFuture.completedFuture(Map.of(AgentState.INTENT,domain,"skillId",skill==null?"general":skill.id(),"skillDescription",skill==null?"一般咨询":skill.description()));
   })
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
  if(client==null) return "我已收到您的需求。已匹配能力："+state.text("skillId")+"（"+state.text("skillDescription")+"）。目前业务查询和写入工具尚在接入，请补充车辆型号、VIN/车牌或服务需求。";
  try { return client.prompt().system("你是专业的汽车4S店售前售后服务顾问。遵循所选业务技能回答。不得编造库存、价格、预约时段、维修结论或业务记录。未经用户明确确认，不得声称已创建预约或修改订单。当前系统尚未开放写操作工具。回答中文，简洁并明确标注需要补充的信息。")
    .user("匹配技能："+state.text("skillId")+"；技能说明："+state.text("skillDescription")+"；业务分类："+state.text(AgentState.INTENT)+"\n客户问题："+state.text(AgentState.USER_MESSAGE)).call().content();
  } catch(RuntimeException ex) { return "智能服务暂时无法连接模型服务。已匹配能力："+state.text("skillId")+"，请稍后重试或联系服务顾问。"; }
 }
}