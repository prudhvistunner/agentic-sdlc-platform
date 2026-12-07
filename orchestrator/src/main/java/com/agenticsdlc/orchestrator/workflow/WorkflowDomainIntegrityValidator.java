package com.agenticsdlc.orchestrator.workflow;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.model.ArchitectureDecision;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import com.agenticsdlc.orchestrator.repository.ArchitectureDecisionRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class WorkflowDomainIntegrityValidator {

    private final WorkflowTaskRepository taskRepository;
    private final ArchitectureDecisionRepository decisionRepository;

    public WorkflowDomainIntegrityValidator(WorkflowTaskRepository taskRepository,
                                             ArchitectureDecisionRepository decisionRepository) {
        this.taskRepository = taskRepository;
        this.decisionRepository = decisionRepository;
    }

    public void validateSourceTask(UUID workflowRunId, UUID sourceTaskId, int planVersion) {
        if (sourceTaskId == null) {
            return;
        }
        WorkflowTask sourceTask = taskRepository.findById(sourceTaskId)
                .orElseThrow(() -> new InvalidRequestException("Source task does not exist"));
        if (!sourceTask.getWorkflowRunId().equals(workflowRunId)) {
            throw new InvalidRequestException("Source task does not belong to the workflow");
        }
        if (sourceTask.getPlanVersion() != planVersion) {
            throw new InvalidRequestException("Source task plan version is incompatible");
        }
    }

    public void validateSupersedes(UUID workflowRunId, UUID supersedesDecisionId) {
        if (supersedesDecisionId == null) {
            return;
        }
        ArchitectureDecision superseded = decisionRepository.findById(supersedesDecisionId)
                .orElseThrow(() -> new InvalidRequestException("Superseded decision does not exist"));
        if (!superseded.getWorkflowRunId().equals(workflowRunId)) {
            throw new InvalidRequestException("Superseded decision does not belong to the workflow");
        }
    }
}
