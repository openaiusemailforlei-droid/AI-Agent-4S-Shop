package com.foursshop.agent.infrastructure.persistence.record;

/**
 * Persisted conversation message projection.
 *
 * @param role USER or ASSISTANT
 * @param content message text
 */
public record ConversationMessageRow(String role, String content) {
}
