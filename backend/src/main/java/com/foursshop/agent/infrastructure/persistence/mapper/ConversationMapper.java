package com.foursshop.agent.infrastructure.persistence.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.UUID;

/**
 * Persistence mapper for conversation sessions and messages.
 *
 * <p>All SQL statements are maintained in ConversationMapper.xml so that
 * persistence logic remains separate from Java application code.</p>
 */
@Mapper
public interface ConversationMapper {

    /**
     * Finds the tenant primary key using its unique business code.
     *
     * @param tenantCode unique tenant code, for example {@code DEMO-4S}
     * @return tenant UUID, or {@code null} when the tenant does not exist
     * @implNote Called by {@code ChatApplicationService.persistMessage}
     *           before a conversation session is created.
     */
    UUID findTenantIdByCode(@Param("tenantCode") String tenantCode);

    /**
     * Creates a conversation session or refreshes its update timestamp.
     *
     * @param sessionId deterministic UUID assigned to the external session key
     * @param tenantId tenant UUID that owns the session
     * @param userId authenticated user UUID that owns the session
     * @return number of affected rows; normally {@code 1}
     * @implNote Called by {@code ChatApplicationService.persistMessage}
     *           before inserting each message.
     */
    int upsertSession(
            @Param("sessionId") UUID sessionId,
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId
    );

    /**
     * Inserts one user or assistant message into durable PostgreSQL storage.
     *
     * @param sessionId persisted conversation session UUID
     * @param role message role; expected values are USER or ASSISTANT
     * @param content plain-text message content
     * @return number of inserted rows; normally {@code 1}
     * @implNote Called by {@code ChatApplicationService.persistMessage}
     *           after the owning session has been ensured.
     */
    int insertMessage(
            @Param("sessionId") UUID sessionId,
            @Param("role") String role,
            @Param("content") String content
    );
}
