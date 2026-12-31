package com.foursshop.agent.config;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import java.util.concurrent.Executor;
/** Bounded pool prevents long-running agent tasks from consuming servlet threads. */
@Configuration
public class AsyncConfig {
 @Bean public Executor agentExecutor() { ThreadPoolTaskExecutor e=new ThreadPoolTaskExecutor(); e.setCorePoolSize(4); e.setMaxPoolSize(16); e.setQueueCapacity(200); e.setThreadNamePrefix("agent-task-"); e.initialize(); return e; }
}