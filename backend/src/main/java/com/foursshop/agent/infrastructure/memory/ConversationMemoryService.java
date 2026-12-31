package com.foursshop.agent.infrastructure.memory;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

/**
 * Redis adapter for a bounded window of recent conversation messages.
 *
 * <p>PostgreSQL is the durable source of truth. Redis is an optimization only:
 * callers must be able to reconstruct context from PostgreSQL after expiration,
 * restart or cache loss.</p>
 */
@Service
public class ConversationMemoryService {

    private static final int MAX_MESSAGES = 20;
    private static final Duration TTL = Duration.ofHours(12);
    private static final String KEY_PREFIX = "agent:session:";

    private final StringRedisTemplate redis;

    /**
     * Creates the conversation cache adapter.
     *
     * @param redis Spring Data Redis template for string list operations
     * @implNote Called by Spring dependency injection at application startup.
     */
    public ConversationMemoryService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * Appends one message and trims the cache to the most recent 20 messages.
     *
     * @param sessionId tenant- and user-scoped internal session UUID as text
     * @param role message role, normally USER or ASSISTANT
     * @param content message body
     * @return no return value
     * @throws org.springframework.data.redis.RedisConnectionFailureException when Redis is unavailable
     * @implNote Called by ChatApplicationService after the same message is
     *           successfully persisted in PostgreSQL. The caller catches cache
     *           errors so Redis availability never determines message durability.
     */
    public void append(String sessionId, String role, String content) {
        String key = buildKey(sessionId);
        redis.opsForList().rightPush(key, role + "|" + content);
        redis.opsForList().trim(key, -MAX_MESSAGES, -1);
        redis.expire(key, TTL);
    }

    /**
     * Reads the recent conversation messages in chronological order.
     *
     * @param sessionId tenant- and user-scoped internal session UUID as text
     * @return cached messages from oldest to newest, or an empty list on cache miss
     * @throws org.springframework.data.redis.RedisConnectionFailureException when Redis is unavailable
     * @implNote Called by ChatApplicationService.buildRecentHistory. PostgreSQL
     *           is queried by the caller when this method returns an empty list.
     */
    public List<String> recent(String sessionId) {
        List<String> values = redis.opsForList().range(buildKey(sessionId), 0, -1);
        return values == null ? List.of() : values;
    }

    /**
     * Creates the namespaced Redis key for a conversation.
     *
     * @param sessionId tenant- and user-scoped internal session UUID as text
     * @return namespaced Redis list key
     * @throws IllegalArgumentException when session ID is blank
     * @implNote Called by append and recent to keep cache key construction consistent.
     */
    private String buildKey(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("Session ID must not be blank.");
        }
        return KEY_PREFIX + sessionId + ":recent";
    }
}
