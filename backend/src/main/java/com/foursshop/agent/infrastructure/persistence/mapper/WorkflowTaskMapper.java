package com.foursshop.agent.infrastructure.persistence.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.UUID;

/**
 * MyBatis mapper for durable Agent workflow task lifecycle records.
 *
 * <p>SQL is defined in WorkflowTaskMapper.xml. The mapper deliberately exposes
 * lifecycle-specific operations instead of allowing arbitrary status updates.</p>
 */
@Mapper
public interface WorkflowTaskMapper {

    /**
     * Inserts a new task before the Agent graph starts processing the request.
     *
     * @param taskId generated workflow task UUID
     * @param tenantId owning tenant UUID
     * @param sessionId owning conversation session UUID
     * @param taskType task category, currently CHAT
     * @param message original user request stored as JSONB
     * @return number of inserted rows; normally {@code 1}
     * @implNote Called by {@code ChatApplicationService.createTask} before
     *           {@code AgentOrchestrator.run} is invoked.
     */
    int insertTask(
            @Param("taskId") UUID taskId,
            @Param("tenantId") UUID tenantId,
            @Param("sessionId") UUID sessionId,
            @Param("taskType") String taskType,
            @Param("message") String message
    );

    /**
     * Marks a running task as completed and stores its structured result.
     *
     * @param taskId workflow task UUID
     * @param answer final user-facing answer
     * @param intent recognized business intent
     * @return number of updated rows; normally {@code 1}
     * @implNote Called by {@code ChatApplicationService.completeTask} after
     *           the Agent graph has returned a valid response.
     */
    int completeTask(
            @Param("taskId") UUID taskId,
            @Param("answer") String answer,
            @Param("intent") String intent
    );

    /**
     * Marks a running task as failed without exposing internal error details to users.
     *
     * @param taskId workflow task UUID
     * @param errorCode stable application error code
     * @return number of updated rows; normally {@code 1}
     * @implNote Called by {@code ChatApplicationService.failTask} when graph
     *           execution or result persistence fails.
     */
    int failTask(
            @Param("taskId") UUID taskId,
            @Param("errorCode") String errorCode
    );

    /**
     * Pauses a task while required user information is being collected.
     *
     * @param taskId workflow task UUID
     * @param question clarification question shown to the user
     * @return number of updated rows; normally 1
     * @implNote Called by ChatApplicationService when the graph returns
     *           WAITING_USER_INPUT instead of completing business execution.
     */
    int waitForUserInput(
            @Param("taskId") UUID taskId,
            @Param("question") String question
    );

    /**
     * Inserts or restarts the durable record for one graph stage.
     *
     * @param taskId owning workflow task UUID
     * @param stepNo stable sequence number of the graph stage
     * @param stepCode stable stage identifier such as INTENT_RECOGNITION
     * @return affected row count
     * @implNote Called by ChatApplicationService when AgentProgressListener reports
     *           that a LangGraph4j node has started.
     */
    int startTaskStep(
            @Param("taskId") UUID taskId,
            @Param("stepNo") int stepNo,
            @Param("stepCode") String stepCode
    );

    /**
     * Marks every currently running step as completed.
     *
     * @param taskId owning workflow task UUID
     * @return affected row count
     * @implNote Called by ChatApplicationService after the graph returns a validated
     *           result, including WAITING_USER_INPUT results.
     */
    int completeRunningTaskSteps(@Param("taskId") UUID taskId);

    /**
     * Marks the currently running graph step as failed.
     *
     * @param taskId owning workflow task UUID
     * @return affected row count
     * @implNote Called by ChatApplicationService when graph execution fails.
     */
    int failRunningTaskSteps(@Param("taskId") UUID taskId);
}
