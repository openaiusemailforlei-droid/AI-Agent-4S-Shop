package com.foursshop.agent.infrastructure.memory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.util.List;
/** Redis cache for a bounded window of recent messages; PostgreSQL remains the durable record. */
@Service
public class ConversationMemoryService {
 private static final int MAX_MESSAGES=20;
 private static final Duration TTL=Duration.ofHours(12);
 private final StringRedisTemplate redis;
 public ConversationMemoryService(StringRedisTemplate redis) { this.redis=redis; }
 public void append(String sessionId,String role,String content) {
  String key="agent:session:"+sessionId+":recent";
  redis.opsForList().rightPush(key,role+"|"+content);
  redis.opsForList().trim(key,-MAX_MESSAGES,-1);
  redis.expire(key,TTL);
 }
 public List<String> recent(String sessionId) {
  List<String> values=redis.opsForList().range("agent:session:"+sessionId+":recent",0,-1);
  return values==null?List.of():values;
 }
}