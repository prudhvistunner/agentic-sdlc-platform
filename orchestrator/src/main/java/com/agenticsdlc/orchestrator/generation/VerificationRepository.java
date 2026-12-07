package com.agenticsdlc.orchestrator.generation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface VerificationRepository extends JpaRepository<VerificationRun,UUID> {
    List<VerificationRun> findByWorkflowIdOrderByStartedAtAsc(UUID workflowId);
    List<VerificationRun> findByStatus(String status);
}
