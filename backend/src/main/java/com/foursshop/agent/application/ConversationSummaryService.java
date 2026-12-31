package com.foursshop.agent.application;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Creates compact long-term summaries from bounded recent conversation context.
 *
 * <p>Summaries preserve relevant vehicle details, customer-stated preferences,
 * unresolved questions and task progress while excluding irrelevant conversation
 * history. The service never invents missing vehicle or customer facts.</p>
 */
@Service
public class ConversationSummaryService {

    private final ChatClient chatClient;

    /**
     * Creates the summary service with an optional language model.
     *
     * @param chatClients optional Spring AI ChatClient provider
     * @implNote Called by Spring dependency injection at application startup.
     */
    public ConversationSummaryService(ObjectProvider<ChatClient> chatClients) {
        this.chatClient = chatClients.getIfAvailable();
    }

    /**
     * Refreshes a conversation summary using the existing summary and recent turns.
     *
     * @param existingSummary previous durable summary, or null for a new summary
     * @param recentHistory bounded chronological conversation transcript
     * @return new summary, or null when no model is configured or generation fails
     * @implNote Called by ChatApplicationService.refreshSummaryWhenRequired every
     *           10 persisted messages after the initial 20-message window.
     */
    public String refresh(String existingSummary, String recentHistory) {
        if (chatClient == null || !StringUtils.hasText(recentHistory)) {
            return null;
        }

        try {
            return chatClient.prompt()
                    .system("""
                            你负责压缩汽车4S店服务对话的长期记忆。
                            保留已确认的车辆信息（VIN/车牌/车型/年款/里程）、客户明确表达的偏好、
                            已完成事项、未解决问题、预约或维修任务状态及下一步待办。
                            不得推测或补全缺失事实；区分用户陈述与系统查询结果。
                            不要保存密码、令牌、支付凭证等秘密。
                            用中文输出，控制在 1200 个汉字以内，使用结构化短段落。
                            """)
                    .user("已有摘要：\n" + (existingSummary == null ? "无" : existingSummary)
                            + "\n\n近期对话：\n" + recentHistory)
                    .call()
                    .content();
        } catch (RuntimeException exception) {
            // Summary generation is an optimization; the durable message history remains available.
            return null;
        }
    }
}
