package com.agenticsdlc.orchestrator.service;

import com.agenticsdlc.orchestrator.dto.CreateWorkflowRequest;
import com.agenticsdlc.orchestrator.dto.PageResponse;
import com.agenticsdlc.orchestrator.dto.WorkflowResponse;
import com.agenticsdlc.orchestrator.dto.WorkflowTaskResponse;
import com.agenticsdlc.orchestrator.exception.ResourceNotFoundException;
import com.agenticsdlc.orchestrator.model.ScenarioType;
import com.agenticsdlc.orchestrator.model.WorkflowRun;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class WorkflowService {

    private final WorkflowRunRepository workflowRepository;
    private final WorkflowTaskRepository taskRepository;

    public WorkflowService(WorkflowRunRepository workflowRepository,
                           WorkflowTaskRepository taskRepository) {
        this.workflowRepository = workflowRepository;
        this.taskRepository = taskRepository;
    }

    @Transactional
    public WorkflowResponse create(CreateWorkflowRequest request) {
        String original = request.originalRequirement();
        String normalized = normalize(original);
        String name = request.name() == null || request.name().isBlank()
                ? "Workflow " + normalized.substring(0, Math.min(normalized.length(), 80))
                : request.name().trim();
        ScenarioType scenarioType = request.scenarioType() == null
                ? ScenarioType.AMBIGUOUS
                : request.scenarioType();

        WorkflowRun workflow = new WorkflowRun(name, original, normalized, scenarioType);
        return toResponse(workflowRepository.save(workflow));
    }

    @Transactional(readOnly = true)
    public WorkflowResponse get(UUID workflowId) {
        return toResponse(workflowRepository.findById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found")));
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkflowResponse> list(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page must be >= 0 and size must be between 1 and 100");
        }
        Sort sort = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        Page<WorkflowRun> workflows = workflowRepository.findAll(PageRequest.of(page, size, sort));
        return new PageResponse<>(
                workflows.getContent().stream().map(this::toResponse).toList(),
                workflows.getNumber(), workflows.getSize(),
                workflows.getTotalElements(), workflows.getTotalPages());
    }

    @Transactional(readOnly = true)
    public List<WorkflowTaskResponse> getTasks(UUID workflowId) {
        WorkflowRun workflow = workflowRepository.findById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found"));
        return taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, workflow.getPlanVersion()).stream()
                .map(this::toTaskResponse)
                .toList();
    }

    private String normalize(String requirement) {
        return requirement.replaceAll("\\s+", " ").trim();
    }

    private WorkflowResponse toResponse(WorkflowRun workflow) {
        return new WorkflowResponse(workflow.getId(), workflow.getName(),
                workflow.getOriginalRequirement(), workflow.getNormalizedRequirement(),
                workflow.getScenarioType(), workflow.getStatus(), workflow.getRequirementVersion(),
                workflow.getPlanVersion(), workflow.getCreatedAt(), workflow.getUpdatedAt(),
                workflow.getStartedAt(), workflow.getCompletedAt(), workflow.getFailureReason());
    }

    private WorkflowTaskResponse toTaskResponse(WorkflowTask task) {
        return new WorkflowTaskResponse(task.getId(), task.getWorkflowRunId(), task.getTaskName(),
                task.getDescription(), task.getTaskType(), task.getStatus(), task.getRiskLevel(),
                task.isApprovalRequired(), task.getAttemptCount(), task.getMaxRetries(),
                task.getPlanVersion(), task.getCreatedAt(), task.getUpdatedAt(),
                task.getStartedAt(), task.getCompletedAt(), task.getFailureReason());
    }
}
