package com.foursshop.agent.infrastructure.persistence.record;

import java.util.UUID;

/**
 * Persisted knowledge chunk projection used for vector indexing and lifecycle operations.
 *
 * @param id stable chunk UUID shared with the vector-store document ID
 * @param documentId parent knowledge document UUID
 * @param chunkNo zero-based chunk sequence number
 * @param content extracted chunk text
 */
public record KnowledgeChunkRow(UUID id, UUID documentId, Integer chunkNo, String content) {
}
