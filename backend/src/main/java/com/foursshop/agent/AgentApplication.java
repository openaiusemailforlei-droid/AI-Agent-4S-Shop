package com.foursshop.agent;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Spring Boot entry point for the AI Agent 4S Shop backend.
 */
@SpringBootApplication
@MapperScan("com.foursshop.agent.infrastructure.persistence.mapper")
public class AgentApplication {

    /**
     * Starts the Spring application context and embedded web server.
     *
     * @param args command-line arguments passed by the Java runtime
     * @return no return value; the application remains active until shutdown
     * @implNote Called by the JVM when the backend process starts.
     */
    public static void main(String[] args) {
        SpringApplication.run(AgentApplication.class, args);
    }
}
