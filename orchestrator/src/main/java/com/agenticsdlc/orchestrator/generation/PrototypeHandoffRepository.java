package com.agenticsdlc.orchestrator.generation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface PrototypeHandoffRepository extends JpaRepository<PrototypeHandoffDecision,UUID> {
    Optional<PrototypeHandoffDecision> findByWorkflowIdAndRequirementVersionAndPlanVersion(UUID id,int rv,int pv);
    List<PrototypeHandoffDecision> findByWorkflowIdOrderByDecidedAtAsc(UUID id);
}
