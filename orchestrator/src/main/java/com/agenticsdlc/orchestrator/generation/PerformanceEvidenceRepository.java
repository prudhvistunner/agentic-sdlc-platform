package com.agenticsdlc.orchestrator.generation;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface PerformanceEvidenceRepository extends JpaRepository<PerformanceEvidence,UUID> {
    List<PerformanceEvidence> findByWorkflowIdOrderByRecordedAtAsc(UUID workflowId);
}
