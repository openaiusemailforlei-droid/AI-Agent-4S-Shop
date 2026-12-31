package com.foursshop.agent.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.task.DelegatingSecurityContextAsyncTaskExecutor;

/** Bounded executor that propagates the authenticated request context to worker threads. */
@Configuration
public class AsyncConfig {
    /**
     * Creates the Agent task executor.
     *
     * @return bounded executor with Spring Security context propagation
     * @implNote Injected by ChatApplicationService.stream; preserves the caller's
     *           authenticated identity during asynchronous SSE execution.
     */
    @Bean
    public AsyncTaskExecutor agentExecutor() {
        ThreadPoolTaskExecutor delegate = new ThreadPoolTaskExecutor();
        delegate.setCorePoolSize(4);
        delegate.setMaxPoolSize(16);
        delegate.setQueueCapacity(200);
        delegate.setThreadNamePrefix("agent-task-");
        delegate.initialize();
        return new DelegatingSecurityContextAsyncTaskExecutor(delegate);
    }
}
