package com.foursshop.agent.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Optional Spring AI chat-model configuration.
 *
 * <p>The application remains startable without an LLM credential. In that mode,
 * AgentOrchestrator uses a deterministic explanatory fallback and does not claim
 * that a model-backed business lookup was completed.</p>
 */
@Configuration
@ConditionalOnProperty(prefix = "spring.ai.openai", name = "api-key")
public class LlmConfig {

    /**
     * Builds the reusable Spring AI ChatClient from Boot's configured model builder.
     *
     * @param builder auto-configured ChatClient builder
     * @return configured ChatClient used for model prompts and tool calling
     * @implNote Called by Spring during context initialization when the OpenAI
     *           API key property is present. Injected into AgentOrchestrator and
     *           ConversationSummaryService through ObjectProvider.
     */
    @Bean
    public ChatClient chatClient(ChatClient.Builder builder) {
        return builder.build();
    }
}
