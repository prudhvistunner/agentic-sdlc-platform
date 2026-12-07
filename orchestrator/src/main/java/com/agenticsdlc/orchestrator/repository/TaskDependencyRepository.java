package com.agenticsdlc.orchestrator.repository;

import com.agenticsdlc.orchestrator.model.TaskDependency;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import com.agenticsdlc.orchestrator.model.TaskStatus;

import java.util.List;
import java.util.UUID;

public interface TaskDependencyRepository extends JpaRepository<TaskDependency, UUID> {
    List<TaskDependency> findByTaskId(UUID taskId);
    List<TaskDependency> findByWorkflowRunIdAndTaskId(UUID workflowRunId, UUID taskId);
    List<TaskDependency> findByWorkflowRunIdAndPlanVersion(UUID workflowRunId, int planVersion);
    @Query("""
            select count(d) from TaskDependency d
            where d.workflowRunId = :workflowId and d.taskId = :taskId and d.planVersion = :planVersion
            and not exists (select t.id from WorkflowTask t where t.id = d.dependsOnTaskId
                and t.workflowRunId = :workflowId and t.planVersion = :planVersion and t.status = :success)
            """)
    long countIncompletePrerequisites(@Param("workflowId") UUID workflowId, @Param("taskId") UUID taskId,
                                      @Param("planVersion") int planVersion, @Param("success") TaskStatus success);

    boolean existsByWorkflowRunIdAndTaskIdAndDependsOnTaskIdAndPlanVersion(
            UUID workflowRunId, UUID taskId, UUID dependsOnTaskId, int planVersion);
}
