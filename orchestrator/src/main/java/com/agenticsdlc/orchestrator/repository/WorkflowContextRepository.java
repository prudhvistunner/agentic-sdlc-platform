package com.agenticsdlc.orchestrator.repository;

import com.agenticsdlc.orchestrator.model.WorkflowContext;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface WorkflowContextRepository extends JpaRepository<WorkflowContext, UUID> {
    List<WorkflowContext> findByWorkflowRunIdAndContextKeyAndContextVersion(
            UUID workflowRunId, String contextKey, int contextVersion);
    List<WorkflowContext> findByWorkflowRunIdAndContextKeyOrderByPlanVersionAsc(UUID workflowRunId, String contextKey);
    List<WorkflowContext> findByWorkflowRunIdAndPlanVersion(UUID workflowRunId, int planVersion);
}
