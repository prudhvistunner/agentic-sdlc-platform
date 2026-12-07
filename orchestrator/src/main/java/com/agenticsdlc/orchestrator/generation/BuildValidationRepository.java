package com.agenticsdlc.orchestrator.generation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface BuildValidationRepository extends JpaRepository<BuildValidationAttempt,UUID> {
    List<BuildValidationAttempt> findByWorkflowIdOrderByStartedAtAsc(UUID id);
    List<BuildValidationAttempt> findByStatus(String status);
}
