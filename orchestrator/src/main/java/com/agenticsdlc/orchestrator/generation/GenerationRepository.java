package com.agenticsdlc.orchestrator.generation;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface GenerationRepository extends JpaRepository<GenerationAttempt,UUID> {
    Optional<GenerationAttempt> findByPlanningAttemptId(UUID id);
    List<GenerationAttempt> findByWorkflowIdOrderByStartedAtAsc(UUID id);
    List<GenerationAttempt> findByStatus(GenerationAttempt.Status status);
}
