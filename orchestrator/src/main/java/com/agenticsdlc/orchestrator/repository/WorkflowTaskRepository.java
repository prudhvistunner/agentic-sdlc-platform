package com.agenticsdlc.orchestrator.repository;

import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WorkflowTaskRepository extends JpaRepository<WorkflowTask, UUID> {
    List<WorkflowTask> findByWorkflowRunId(UUID workflowRunId);
    List<WorkflowTask> findByWorkflowRunIdAndStatus(UUID workflowRunId, TaskStatus status);
    List<WorkflowTask> findByWorkflowRunIdAndPlanVersion(UUID workflowRunId, int planVersion);
    List<WorkflowTask> findByWorkflowRunIdAndPlanVersionAndStatus(UUID workflowRunId, int planVersion, TaskStatus status);
}
