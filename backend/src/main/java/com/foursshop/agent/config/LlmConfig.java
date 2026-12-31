package com.foursshop.agent.config;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
/** Creates a Spring AI client only when a provider credential is configured. */
@Configuration
@ConditionalOnProperty(prefix="spring.ai.openai",name="api-key")
public class LlmConfig {
 @Bean ChatClient chatClient(ChatClient.Builder builder) { return builder.build(); }
}