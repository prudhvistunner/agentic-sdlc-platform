package com.agenticsdlc.orchestrator.analysis;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface RequirementAnalysisRepository extends JpaRepository<RequirementAnalysisAttempt, UUID> {
    List<RequirementAnalysisAttempt> findByWorkflowIdOrderByRequirementVersionAsc(UUID workflowId);
    boolean existsByWorkflowId(UUID workflowId);
    List<RequirementAnalysisAttempt> findByStatus(RequirementAnalysisAttempt.Status status);
}
