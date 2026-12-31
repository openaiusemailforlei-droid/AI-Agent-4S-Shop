package com.foursshop.agent.domain.agent;

import com.foursshop.agent.application.dto.ChatRequest;
import com.foursshop.agent.application.dto.ChatResponse;
import com.foursshop.agent.domain.skill.SkillDefinition;
import com.foursshop.agent.domain.skill.SkillRegistry;
import com.foursshop.agent.domain.tool.DealershipReadTools;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;

/**
 * Single-Agent LangGraph4j orchestration boundary.
 *
 * <p>The graph currently performs intent/Skill recognition, a read-only policy
 * checkpoint and answer synthesis. Spring AI tools are explicitly attached to
 * the model request; write tools are not registered.</p>
 */
@Component
public class AgentOrchestrator {

    private final StateGraph<AgentState> graph;
    private final ChatClient chatClient;
    private final DealershipReadTools dealershipReadTools;

    /**
     * Builds the LangGraph4j graph and stores optional model/tool dependencies.
     *
     * @param chatClients optional Spring AI ChatClient provider
     * @param skillRegistry PostgreSQL-backed Skill catalogue
     * @param dealershipReadTools read-only business query tools
     * @throws GraphStateException when the graph definition is invalid
     * @implNote Called by Spring dependency injection during application startup.
     */
    public AgentOrchestrator(
            ObjectProvider<ChatClient> chatClients,
            SkillRegistry skillRegistry,
            DealershipReadTools dealershipReadTools
    ) throws GraphStateException {
        this.chatClient = chatClients.getIfAvailable();
        this.dealershipReadTools = dealershipReadTools;

        graph = new StateGraph<>(AgentState::new)
                .addNode("understand", (state, config) -> {
                    SkillDefinition skill = skillRegistry.resolve(
                            state.text(AgentState.USER_MESSAGE)).orElse(null);
                    String domain = skill == null ? "GENERAL" : skill.domain();

                    return CompletableFuture.completedFuture(Map.of(
                            AgentState.INTENT, domain,
                            "skillId", skill == null ? "general" : skill.id(),
                            "skillDescription", skill == null ? "一般咨询" : skill.description()
                    ));
                })
                .addNode("policy", (state, config) ->
                        CompletableFuture.completedFuture(Map.of("policyStatus", "READ_ONLY")))
                .addNode("respond", (state, config) ->
                        CompletableFuture.completedFuture(Map.of(
                                AgentState.ANSWER, composeAnswer(state))))
                .addEdge(START, "understand")
                .addEdge("understand", "policy")
                .addEdge("policy", "respond")
                .addEdge("respond", END);
    }

    /**
     * Invokes the compiled Agent graph for one user message.
     *
     * @param request validated chat request
     * @param summary durable long-term conversation summary
     * @param recentHistory bounded recent conversation turns
     * @return response containing answer, recognized intent and provisional task ID
     * @throws IllegalStateException when graph execution fails
     * @implNote Called by {@code ChatApplicationService.chat} after the user message
     *           and workflow task have been persisted.
     */
    public ChatResponse run(ChatRequest request, String summary, String recentHistory) {
        try {
            AgentState state = graph.compile().invoke(Map.of(
                    AgentState.USER_MESSAGE, request.message(),
                    AgentState.SESSION_ID, request.sessionId(),
                    AgentState.SUMMARY, summary == null ? "" : summary,
                    AgentState.HISTORY, recentHistory == null ? "" : recentHistory
            )).get();

            return new ChatResponse(
                    request.sessionId(),
                    UUID.randomUUID().toString(),
                    "COMPLETED",
                    state.text(AgentState.ANSWER),
                    state.text(AgentState.INTENT),
                    List.of()
            );
        } catch (Exception exception) {
            throw new IllegalStateException("Agent workflow execution failed", exception);
        }
    }

    /**
     * Generates a response with the selected Skill and read-only business tools.
     *
     * @param state current LangGraph4j state after intent recognition and policy check
     * @return model answer or deterministic fallback when no model is configured
     * @implNote Called only by the LangGraph4j {@code respond} node. Spring AI
     *           executes a selected @Tool method and feeds its result back to the model.
     */
    private String composeAnswer(AgentState state) {
        if (chatClient == null) {
            return "我已收到您的需求。已匹配能力：" + state.text("skillId")
                    + "（" + state.text("skillDescription")
                    + "）。当前未配置模型 API Key，暂时无法执行智能业务查询。";
        }

        try {
            return chatClient.prompt()
                    .system("""
                            你是专业的汽车4S店售前售后服务助手。
                            只能依据用户输入和工具返回的真实数据回答。
                            你可以使用本次请求提供的只读车辆、维修工单、配件库存和保养计划工具。
                            不得编造库存、价格、预约时段、维修结论或业务记录。
                            数据库库存数量只是查询时的记录，不代表已锁定或实时可售。
                            当前没有任何写操作工具；不得声称已创建预约、订单或修改业务数据。
                            如缺少 VIN、车牌、车型代码或里程，应先询问用户补充。
                            用中文回答，并区分数据库事实与一般性建议。
                            """)
                    .user("长期会话摘要：\\n" + state.text(AgentState.SUMMARY)
                            + "\\n近期对话：\\n" + state.text(AgentState.HISTORY)
                            + "\\n匹配技能：" + state.text("skillId")
                            + "；技能说明：" + state.text("skillDescription")
                            + "；业务分类：" + state.text(AgentState.INTENT)
                            + "\\n客户当前问题：" + state.text(AgentState.USER_MESSAGE))
                    .tools(dealershipReadTools)
                    .call()
                    .content();
        } catch (RuntimeException exception) {
            return "智能服务暂时无法完成查询。已匹配能力：" + state.text("skillId")
                    + "，请稍后重试或联系服务顾问。";
        }
    }
}
