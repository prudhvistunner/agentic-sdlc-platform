package com.agenticsdlc.orchestrator.repository;

import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkflowTaskRepository extends JpaRepository<WorkflowTask, UUID> {
    List<WorkflowTask> findByWorkflowRunId(UUID workflowRunId);
    List<WorkflowTask> findByWorkflowRunIdAndStatus(UUID workflowRunId, TaskStatus status);
    List<WorkflowTask> findByStatus(TaskStatus status);
    List<WorkflowTask> findByWorkflowRunIdAndPlanVersion(UUID workflowRunId, int planVersion);
    List<WorkflowTask> findByWorkflowRunIdAndPlanVersionAndStatus(UUID workflowRunId, int planVersion, TaskStatus status);
    long countByWorkflowRunIdAndPlanVersion(UUID workflowRunId, int planVersion);
    long countByWorkflowRunIdAndPlanVersionAndStatus(UUID workflowRunId, int planVersion, TaskStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select task from WorkflowTask task where task.id = :id")
    Optional<WorkflowTask> findWithLockById(@Param("id") UUID id);
}
