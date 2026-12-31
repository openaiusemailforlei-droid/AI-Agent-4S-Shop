# Durable workflow recovery design

## Scope of this increment

Migration `008_workflow_reliability.sql` adds database structures for durable task
attempts, graph checkpoints, human handoff, compensation actions, confirmation
ownership and an outbox. It is a persistence foundation, not a claim that automatic
replay, booking writes, compensation execution or MCP integration is already active.

## Task lifecycle

A task is the stable business request. An attempt is one execution of that task.
A retry creates a new attempt number and a new attempt idempotency key; it must not
reuse the original attempt record. The task's `attempt_no`, `max_attempts` and
`next_retry_at` fields control whether another attempt is eligible.

Recommended state transitions:

- `RUNNING -> COMPLETED` after result validation and durable result persistence.
- `RUNNING -> FAILED` for a non-retryable failure.
- `RUNNING -> RETRY_WAIT -> RUNNING` only for an explicitly retryable, idempotent step.
- `RUNNING -> WAITING_USER_INPUT` when clarification is required.
- `RUNNING -> WAITING_CONFIRMATION` for a write proposal awaiting a separately
  authenticated user decision.
- `RUNNING -> WAITING_HUMAN` when policy or an unrecoverable failure requires staff.
- `RUNNING -> CANCELLED` only after cancellation is accepted and in-flight work is safe.

Do not transition a failed task to RUNNING merely by changing its status. Recovery
must first inspect the last durable checkpoint, completed steps, tool-call records,
idempotency keys and any outstanding compensation actions.

## Recovery and concurrency

1. A worker claims a task with a short lease and records its worker identifier.
2. The worker creates a `task_attempt` row before executing a new attempt.
3. Heartbeats update the attempt and task lease. A stale lease is a recovery candidate,
   not proof that the previous worker did nothing.
4. Before repeating a step, inspect its persisted status and tool-call idempotency key.
5. A side-effecting tool must implement its own idempotency contract. A database
   idempotency key alone cannot make an external provider exactly-once.
6. A graph checkpoint is usable only when the graph implementation writes and reads
   a compatible checkpoint format. The table does not automatically enable
   LangGraph4j checkpoint/replay.

## Human handoff and compensation

A human handoff is tenant-scoped and has a single active handoff per task. The context
must contain only the minimum information required for staff resolution. Resolving a
handoff does not itself execute a business action; a separately authorized workflow
must validate the resolution and continue the task.

Compensation actions are durable instructions, not automatic rollback. Each action
must be registered by a known business handler, use a stable idempotency key, and
record its result. If compensation fails or its effect is uncertain, set
`MANUAL_REVIEW` and route to staff rather than retrying blindly.

## Confirmation security

A confirmation record must be tied to the task tenant and the authenticated requester.
The decision endpoint must reload the pending record, compare tenant and user scope,
check expiry and current business preconditions, and atomically claim the PENDING
record before invoking a whitelisted handler. Never accept a handler name, SQL,
tool code or target tenant from the browser or model output.

The current application still has read-only business tools. Do not create an
appointment, order, quote or inventory mutation until a real handler, authorization
policy, availability/precondition query, idempotency behavior and audit trail exist.

## Outbox

Write the business row and its outbox event in the same PostgreSQL transaction.
A dispatcher publishes pending events and marks them published only after broker
acknowledgement. Consumers must be idempotent because delivery is at-least-once.

## Implemented human handoff API

The current application exposes two tenant-scoped endpoints:

- `POST /api/v1/tasks/{taskId}/handoff`: the authenticated task owner may request
  assistance with one allow-listed reason code: `USER_REQUEST`, `LOW_CONFIDENCE`,
  `POLICY_RESTRICTION`, `TOOL_FAILURE` or `BUSINESS_EXCEPTION`.
- `GET /api/v1/tasks/handoffs`: dealership staff roles can view the current
  tenant's open handoff inbox. Customer roles are denied.

Example request body:

```json
{
  "reason": "USER_REQUEST"
}
```

The service checks task ownership through the task's conversation session, changes
only `FAILED` or `WAITING_USER_INPUT` tasks to `WAITING_HUMAN`, and inserts the
handoff row in the same transaction. This intentionally excludes `RUNNING` tasks:
the current graph worker has no cancellation protocol, so changing its database
status would create a false impression that execution had stopped.

The inbox returns minimal metadata only; it does not expose original conversation
content or arbitrary model-generated context. Staff assignment, resolution,
authorization to resume, and graph replay remain future work.
