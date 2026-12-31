-- Additional lifecycle state for document ingestion and governed publication.
ALTER TABLE knowledge.document
    ADD COLUMN IF NOT EXISTS index_status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    ADD COLUMN IF NOT EXISTS embedding_model VARCHAR(120),
    ADD COLUMN IF NOT EXISTS published_by UUID REFERENCES iam.app_user(id),
    ADD COLUMN IF NOT EXISTS revoked_reason VARCHAR(500);

CREATE INDEX IF NOT EXISTS idx_knowledge_document_publication
    ON knowledge.document (tenant_id, knowledge_base_id, status, index_status);

CREATE INDEX IF NOT EXISTS idx_knowledge_chunk_vector
    ON knowledge.document_chunk (vector_id)
    WHERE vector_id IS NOT NULL;
