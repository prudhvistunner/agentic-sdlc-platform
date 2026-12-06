package com.agenticsdlc.orchestrator.workflow.persist;

import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class RestartReconciliationService {
    private final WorkflowRunRepository workflowRepository;
    private final TaskExecutionPersistenceService persistence;

    public RestartReconciliationService(WorkflowRunRepository workflowRepository,
                                        TaskExecutionPersistenceService persistence) {
        this.workflowRepository = workflowRepository;
        this.persistence = persistence;
    }

    public void reconcileInterruptedTasks() {
        for (WorkflowStatus status : List.of(WorkflowStatus.RUNNING, WorkflowStatus.VALIDATING)) {
            for (var workflow : workflowRepository.findByStatus(status)) {
                persistence.stopWorkflow(workflow.getId(), workflow.getPlanVersion(), "Interrupted by application restart");
            }
        }
    }
}
