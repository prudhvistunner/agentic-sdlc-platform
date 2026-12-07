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
    private final com.agenticsdlc.orchestrator.generation.GenerationState generationState;
    private final com.agenticsdlc.orchestrator.generation.GenerationRepository generationRepository;

    public RestartReconciliationService(WorkflowRunRepository workflowRepository,
                                        TaskExecutionPersistenceService persistence,
                                        com.agenticsdlc.orchestrator.analysis.RequirementAnalysisState analysisState,
                                        com.agenticsdlc.orchestrator.generation.GenerationState generationState,
                                        com.agenticsdlc.orchestrator.generation.GenerationRepository generationRepository) {
        this.workflowRepository = workflowRepository;
        this.persistence = persistence;
        this.analysisState = analysisState;
        this.generationState = generationState;
        this.generationRepository = generationRepository;
    }

    public void reconcileInterruptedTasks() {
        for (var workflow : workflowRepository.findByStatus(WorkflowStatus.ANALYZING)) {
            analysisState.reconcile(workflow.getId());
        }
        for (var attempt : generationRepository.findByStatus(com.agenticsdlc.orchestrator.generation.GenerationAttempt.Status.RUNNING)) {
            generationState.reconcile(attempt.getWorkflowId(), attempt.getId());
        }
        for (WorkflowStatus status : List.of(WorkflowStatus.RUNNING, WorkflowStatus.VALIDATING)) {
            for (var workflow : workflowRepository.findByStatus(status)) {
                if (status == WorkflowStatus.VALIDATING && generationState.awaitingArtifactValidation(workflow.getId(), workflow.getRequirementVersion(), workflow.getPlanVersion())) continue;
                persistence.stopWorkflow(workflow.getId(), workflow.getPlanVersion(), "Interrupted by application restart");
            }
        }
    }
}
