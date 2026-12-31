-- Extend the initial 4S dealership schema with database-managed capabilities,
-- workflow execution details and versioned knowledge chunks.
-- This file is executed after 001_schema.sql by the PostgreSQL container entrypoint.

CREATE TABLE IF NOT EXISTS agent.skill_definition (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    skill_code VARCHAR(80) NOT NULL UNIQUE,
    domain VARCHAR(50) NOT NULL,
    description VARCHAR(500) NOT NULL,
    trigger_terms TEXT NOT NULL,
    tool_names TEXT NOT NULL DEFAULT '',
    priority INTEGER NOT NULL DEFAULT 100,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    version INTEGER NOT NULL DEFAULT 1,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_skill_definition_enabled_priority
    ON agent.skill_definition (enabled, priority);

CREATE TABLE IF NOT EXISTS agent.tool_definition (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tool_code VARCHAR(100) NOT NULL UNIQUE,
    tool_type VARCHAR(30) NOT NULL,
    description VARCHAR(500) NOT NULL,
    input_schema JSONB NOT NULL DEFAULT '{}'::jsonb,
    required_roles TEXT NOT NULL DEFAULT '',
    risk_level VARCHAR(20) NOT NULL DEFAULT 'LOW',
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS workflow.task_execution (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES workflow.task(id),
    execution_no INTEGER NOT NULL,
    graph_name VARCHAR(100) NOT NULL,
    status VARCHAR(30) NOT NULL,
    trace_id VARCHAR(100),
    checkpoint_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at TIMESTAMPTZ,
    UNIQUE (task_id, execution_no)
);

CREATE TABLE IF NOT EXISTS workflow.task_dependency (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES workflow.task(id),
    depends_on_task_id UUID NOT NULL REFERENCES workflow.task(id),
    dependency_type VARCHAR(40) NOT NULL DEFAULT 'BLOCKS',
    status VARCHAR(30) NOT NULL DEFAULT 'WAITING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (task_id <> depends_on_task_id),
    UNIQUE (task_id, depends_on_task_id)
);

CREATE TABLE IF NOT EXISTS workflow.tool_call (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES workflow.task(id),
    step_id UUID REFERENCES workflow.task_step(id),
    tool_code VARCHAR(100) NOT NULL,
    input_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    output_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    status VARCHAR(30) NOT NULL,
    idempotency_key VARCHAR(150) NOT NULL UNIQUE,
    error_code VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_tool_call_task_created
    ON workflow.tool_call (task_id, created_at);

CREATE TABLE IF NOT EXISTS knowledge.knowledge_base (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES iam.tenant(id),
    knowledge_base_code VARCHAR(80) NOT NULL,
    knowledge_base_name VARCHAR(160) NOT NULL,
    domain VARCHAR(50) NOT NULL,
    description TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, knowledge_base_code)
);

ALTER TABLE knowledge.document
    ADD COLUMN IF NOT EXISTS knowledge_base_id UUID
        REFERENCES knowledge.knowledge_base(id),
    ADD COLUMN IF NOT EXISTS source_authority VARCHAR(30) NOT NULL DEFAULT 'INTERNAL',
    ADD COLUMN IF NOT EXISTS published_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS revoked_at TIMESTAMPTZ;

CREATE TABLE IF NOT EXISTS knowledge.document_chunk (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id UUID NOT NULL REFERENCES knowledge.document(id),
    chunk_no INTEGER NOT NULL,
    content TEXT NOT NULL,
    token_count INTEGER,
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    vector_id VARCHAR(120),
    checksum VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (document_id, chunk_no)
);

CREATE INDEX IF NOT EXISTS idx_document_chunk_document
    ON knowledge.document_chunk (document_id, chunk_no);

CREATE INDEX IF NOT EXISTS idx_document_tenant_status
    ON knowledge.document (tenant_id, status, effective_from, effective_to);

-- Capability catalogue used for progressive Skill disclosure.
INSERT INTO agent.skill_definition
    (skill_code, domain, description, trigger_terms, tool_names, priority)
VALUES
    ('vehicle-sales', 'SALES', '车型推荐、配置对比、购车咨询和报价', '买车|车型|配置|报价|优惠|suv', 'vehicle.search|quote.preview', 10),
    ('test-drive', 'SALES', '试驾预约与预约查询', '试驾|预约试驾', 'test-drive.availability|test-drive.create', 20),
    ('customer', 'CUSTOMER', '客户档案与客户归属查询', '客户|联系方式|客户档案', 'customer.lookup', 30),
    ('vehicle-profile', 'VEHICLE', 'VIN、车牌、车辆信息和车辆历史', 'vin|车牌|车辆信息|车辆历史|我的车', 'vehicle.lookup', 40),
    ('maintenance', 'AFTER_SALES', '保养周期、保养项目和保养预约', '保养|保养周期|保养项目', 'maintenance.plan|service.availability|service.booking', 50),
    ('repair', 'AFTER_SALES', '故障咨询、维修接待和维修进度', '维修|故障|异响|启动困难|维修进度', 'repair.order.lookup|repair.intake', 60),
    ('parts', 'PARTS', '配件适配、库存和价格查询', '配件|零件|库存|零部件', 'parts.search|parts.stock', 70),
    ('knowledge', 'KNOWLEDGE', '企业 SOP、车辆手册、质保政策和技术知识检索', '手册|政策|质保|sop|规定|怎么操作', 'knowledge.search', 80)
ON CONFLICT (skill_code) DO UPDATE SET
    domain = EXCLUDED.domain,
    description = EXCLUDED.description,
    trigger_terms = EXCLUDED.trigger_terms,
    tool_names = EXCLUDED.tool_names,
    priority = EXCLUDED.priority,
    enabled = TRUE,
    version = agent.skill_definition.version + 1,
    updated_at = now();

-- A default knowledge base for the demo tenant. Document ingestion remains explicit.
INSERT INTO knowledge.knowledge_base
    (tenant_id, knowledge_base_code, knowledge_base_name, domain, description)
SELECT id, 'DEALER-HANDBOOK', '4S店企业知识库', 'GENERAL',
       '经审核发布的企业制度、服务流程、车辆手册和维修技术资料'
FROM iam.tenant
WHERE tenant_code = 'DEMO-4S'
ON CONFLICT (tenant_id, knowledge_base_code) DO NOTHING;
