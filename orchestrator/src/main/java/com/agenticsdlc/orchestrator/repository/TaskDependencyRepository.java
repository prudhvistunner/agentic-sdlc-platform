package com.agenticsdlc.orchestrator.repository;

import com.agenticsdlc.orchestrator.model.TaskDependency;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface TaskDependencyRepository extends JpaRepository<TaskDependency, UUID> {
    List<TaskDependency> findByTaskId(UUID taskId);
    List<TaskDependency> findByWorkflowRunIdAndTaskId(UUID workflowRunId, UUID taskId);
    List<TaskDependency> findByWorkflowRunIdAndPlanVersion(UUID workflowRunId, int planVersion);
    boolean existsByWorkflowRunIdAndTaskIdAndDependsOnTaskIdAndPlanVersion(
            UUID workflowRunId, UUID taskId, UUID dependsOnTaskId, int planVersion);
}
