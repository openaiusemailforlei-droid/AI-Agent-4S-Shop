package com.foursshop.agent.config;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
/** Development-only security baseline; JWT and fine-grained RBAC are in the IAM implementation phase. */
@Configuration
public class SecurityConfig {
 @Bean SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception { return http.csrf(csrf->csrf.disable()).authorizeHttpRequests(auth->auth.requestMatchers("/actuator/health","/api/v1/chat/**").permitAll().anyRequest().authenticated()).httpBasic(Customizer.withDefaults()).build(); }
}