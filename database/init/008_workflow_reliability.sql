-- Durable workflow reliability foundation.
-- This migration adds persistence primitives only. It does not enable business writes,
-- automatic retries, LangGraph checkpoint replay or compensation execution by itself.

ALTER TABLE workflow.task
    ADD COLUMN IF NOT EXISTS parent_task_id UUID REFERENCES workflow.task(id),
    ADD COLUMN IF NOT EXISTS attempt_no INTEGER NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS max_attempts INTEGER NOT NULL DEFAULT 3,
    ADD COLUMN IF NOT EXISTS next_retry_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS lease_owner VARCHAR(160),
    ADD COLUMN IF NOT EXISTS lease_until TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS failure_code VARCHAR(100),
    ADD COLUMN IF NOT EXISTS cancelled_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS cancel_reason VARCHAR(500);

ALTER TABLE workflow.task_step
    ADD COLUMN IF NOT EXISTS max_retries INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS last_error_code VARCHAR(100),
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(180),
    ADD COLUMN IF NOT EXISTS compensation_status VARCHAR(30) NOT NULL DEFAULT 'NOT_REQUIRED',
    ADD COLUMN IF NOT EXISTS checkpoint_json JSONB NOT NULL DEFAULT '{}'::jsonb;

ALTER TABLE workflow.pending_confirmation
    ADD COLUMN IF NOT EXISTS tenant_id UUID REFERENCES iam.tenant(id),
    ADD COLUMN IF NOT EXISTS requested_by UUID REFERENCES iam.app_user(id),
    ADD COLUMN IF NOT EXISTS decided_by UUID REFERENCES iam.app_user(id),
    ADD COLUMN IF NOT EXISTS decision VARCHAR(20),
    ADD COLUMN IF NOT EXISTS decision_reason VARCHAR(500),
    ADD COLUMN IF NOT EXISTS payload_hash VARCHAR(128),
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(180),
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN IF NOT EXISTS decided_at TIMESTAMPTZ;

-- Backfill ownership from the task/session relationship where available.
UPDATE workflow.pending_confirmation pc
SET tenant_id = t.tenant_id,
    requested_by = s.user_id,
    updated_at = COALESCE(pc.updated_at, pc.created_at, now())
FROM workflow.task t
LEFT JOIN agent.conversation_session s
       ON s.id = t.session_id
      AND s.tenant_id = t.tenant_id
WHERE pc.task_id = t.id
  AND (pc.tenant_id IS NULL OR pc.requested_by IS NULL);

CREATE TABLE IF NOT EXISTS workflow.task_attempt (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES workflow.task(id),
    attempt_number INTEGER NOT NULL,
    status VARCHAR(30) NOT NULL,
    worker_id VARCHAR(160),
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    heartbeat_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    failure_code VARCHAR(100),
    failure_detail TEXT,
    idempotency_key VARCHAR(180) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_task_attempt_number UNIQUE (task_id, attempt_number),
    CONSTRAINT ck_task_attempt_status CHECK (
        status IN ('RUNNING', 'SUCCEEDED', 'FAILED', 'ABANDONED', 'CANCELLED')
    )
);

CREATE INDEX IF NOT EXISTS idx_task_attempt_recovery
    ON workflow.task_attempt (status, heartbeat_at, started_at);

CREATE TABLE IF NOT EXISTS workflow.task_checkpoint (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES workflow.task(id),
    graph_name VARCHAR(100) NOT NULL,
    checkpoint_namespace VARCHAR(200) NOT NULL DEFAULT '',
    checkpoint_key VARCHAR(200) NOT NULL,
    checkpoint_json JSONB NOT NULL,
    checkpoint_version INTEGER NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (task_id, graph_name, checkpoint_namespace, checkpoint_key)
);

CREATE INDEX IF NOT EXISTS idx_task_checkpoint_latest
    ON workflow.task_checkpoint (task_id, graph_name, created_at DESC);

CREATE TABLE IF NOT EXISTS workflow.human_handoff (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES iam.tenant(id),
    task_id UUID NOT NULL REFERENCES workflow.task(id),
    requested_by UUID REFERENCES iam.app_user(id),
    assigned_to UUID REFERENCES iam.app_user(id),
    handoff_reason VARCHAR(100) NOT NULL,
    context_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    status VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    resolution_note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at TIMESTAMPTZ,
    CONSTRAINT ck_human_handoff_status CHECK (
        status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'RESOLVED', 'CANCELLED')
    )
);

CREATE INDEX IF NOT EXISTS idx_human_handoff_inbox
    ON workflow.human_handoff (tenant_id, status, created_at DESC);

CREATE UNIQUE INDEX IF NOT EXISTS uq_human_handoff_active_task
    ON workflow.human_handoff (task_id)
    WHERE status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS');

CREATE TABLE IF NOT EXISTS workflow.compensation_action (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES iam.tenant(id),
    task_id UUID NOT NULL REFERENCES workflow.task(id),
    task_step_id UUID REFERENCES workflow.task_step(id),
    action_code VARCHAR(100) NOT NULL,
    input_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    attempt_count INTEGER NOT NULL DEFAULT 0,
    idempotency_key VARCHAR(180) NOT NULL UNIQUE,
    last_error_code VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ,
    CONSTRAINT ck_compensation_status CHECK (
        status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'MANUAL_REVIEW', 'CANCELLED')
    )
);

CREATE INDEX IF NOT EXISTS idx_compensation_pending
    ON workflow.compensation_action (status, created_at)
    WHERE status IN ('PENDING', 'FAILED', 'MANUAL_REVIEW');

CREATE TABLE IF NOT EXISTS workflow.outbox_event (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES iam.tenant(id),
    aggregate_type VARCHAR(80) NOT NULL,
    aggregate_id UUID NOT NULL,
    event_type VARCHAR(120) NOT NULL,
    payload_json JSONB NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    available_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    last_error_code VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_outbox_status CHECK (
        status IN ('PENDING', 'PUBLISHING', 'PUBLISHED', 'FAILED')
    )
);

CREATE INDEX IF NOT EXISTS idx_outbox_dispatch
    ON workflow.outbox_event (available_at, created_at)
    WHERE status IN ('PENDING', 'FAILED');

CREATE INDEX IF NOT EXISTS idx_task_retry_due
    ON workflow.task (next_retry_at, updated_at)
    WHERE status IN ('RETRY_WAIT', 'FAILED');

CREATE INDEX IF NOT EXISTS idx_task_lease_expiry
    ON workflow.task (lease_until)
    WHERE status = 'RUNNING';

CREATE UNIQUE INDEX IF NOT EXISTS uq_task_step_idempotency
    ON workflow.task_step (idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_pending_confirmation_idempotency
    ON workflow.pending_confirmation (idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_pending_confirmation_inbox
    ON workflow.pending_confirmation (tenant_id, status, expires_at);

-- A pending confirmation must be bound to the same tenant as its owning task.
-- The composite ownership is rechecked by application queries; this FK protects
-- task existence while the application enforces the tenant/user authorization.
