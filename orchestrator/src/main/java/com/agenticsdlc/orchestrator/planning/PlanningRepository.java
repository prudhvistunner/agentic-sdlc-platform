package com.agenticsdlc.orchestrator.planning;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface PlanningRepository extends JpaRepository<PlanningAttempt, UUID> {
    List<PlanningAttempt> findByWorkflowIdOrderByPlanVersionAscRequirementVersionAsc(UUID workflowId);
    java.util.Optional<PlanningAttempt> findByWorkflowIdAndRequirementVersionAndPlanVersion(UUID workflowId, int requirementVersion, int planVersion);
    boolean existsByWorkflowIdAndRequirementVersionAndPlanVersion(UUID workflowId, int requirementVersion, int planVersion);
    List<PlanningAttempt> findByStatus(PlanningAttempt.Status status);
}
