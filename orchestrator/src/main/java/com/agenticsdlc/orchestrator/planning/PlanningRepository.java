package com.agenticsdlc.orchestrator.planning;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface PlanningRepository extends JpaRepository<PlanningAttempt, UUID> {
    List<PlanningAttempt> findByWorkflowIdOrderByPlanVersionAscRequirementVersionAsc(UUID workflowId);
    boolean existsByWorkflowIdAndRequirementVersionAndPlanVersion(UUID workflowId, int requirementVersion, int planVersion);
    List<PlanningAttempt> findByStatus(PlanningAttempt.Status status);
}
