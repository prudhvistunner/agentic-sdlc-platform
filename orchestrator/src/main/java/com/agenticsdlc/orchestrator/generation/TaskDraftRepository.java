package com.agenticsdlc.orchestrator.generation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TaskDraftRepository extends JpaRepository<TaskDraftRun,UUID> {
    Optional<TaskDraftRun> findByPlanningAttemptId(UUID id);
    List<TaskDraftRun> findByWorkflowIdOrderByStartedAtAsc(UUID id);
    List<TaskDraftRun> findByStatus(String status);
}
