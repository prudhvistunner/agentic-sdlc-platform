package com.agenticsdlc.orchestrator.workflow.persist;

import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class RestartReconciliationService {
    private final WorkflowRunRepository workflowRepository;
    private final TaskExecutionPersistenceService persistence;
    private final com.agenticsdlc.orchestrator.analysis.RequirementAnalysisState analysisState;

    public RestartReconciliationService(WorkflowRunRepository workflowRepository,
                                        TaskExecutionPersistenceService persistence,
                                        com.agenticsdlc.orchestrator.analysis.RequirementAnalysisState analysisState) {
        this.workflowRepository = workflowRepository;
        this.persistence = persistence;
        this.analysisState = analysisState;
    }

    public void reconcileInterruptedTasks() {
        for (var workflow : workflowRepository.findByStatus(WorkflowStatus.ANALYZING)) {
            analysisState.reconcile(workflow.getId());
        }
        for (WorkflowStatus status : List.of(WorkflowStatus.RUNNING, WorkflowStatus.VALIDATING)) {
            for (var workflow : workflowRepository.findByStatus(status)) {
                persistence.stopWorkflow(workflow.getId(), workflow.getPlanVersion(), "Interrupted by application restart");
            }
        }
    }
}
