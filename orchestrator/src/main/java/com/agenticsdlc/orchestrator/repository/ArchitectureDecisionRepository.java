package com.agenticsdlc.orchestrator.repository;

import com.agenticsdlc.orchestrator.model.ArchitectureDecision;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ArchitectureDecisionRepository extends JpaRepository<ArchitectureDecision, UUID> {
    List<ArchitectureDecision> findByWorkflowRunIdAndPlanVersion(UUID workflowRunId, int planVersion);
}
