package com.agenticsdlc.orchestrator.workflow.persist;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.exception.ResourceNotFoundException;
import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.repository.*;
import com.agenticsdlc.orchestrator.workflow.TaskLifecycleService;
import com.agenticsdlc.orchestrator.workflow.WorkflowLifecycleService;
import com.agenticsdlc.orchestrator.workflow.contracts.*;
import com.agenticsdlc.orchestrator.workflow.gates.EntryGateEvaluator;
import com.agenticsdlc.orchestrator.workflow.gates.ExitGateEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;

@Service
public class TaskExecutionPersistenceService {
    private final WorkflowTaskRepository taskRepository;
    private final WorkflowRunRepository workflowRepository;
    private final TaskDependencyRepository dependencyRepository;
    private final TaskLifecycleService taskLifecycle;
    private final WorkflowLifecycleService workflowLifecycle;
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
    private final EntryGateEvaluator entryGate = new EntryGateEvaluator();
    private final ExitGateEvaluator exitGate = new ExitGateEvaluator();

    public TaskExecutionPersistenceService(WorkflowTaskRepository taskRepository,
                                           WorkflowRunRepository workflowRepository,
                                           TaskDependencyRepository dependencyRepository,
                                           TaskLifecycleService taskLifecycle,
                                           WorkflowLifecycleService workflowLifecycle) {
        this.taskRepository = taskRepository;
        this.workflowRepository = workflowRepository;
        this.dependencyRepository = dependencyRepository;
        this.taskLifecycle = taskLifecycle;
        this.workflowLifecycle = workflowLifecycle;
    }

    private WorkflowRun lockedWorkflow(UUID id) {
        return workflowRepository.findWithLockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + id + " was not found"));
    }

    @Transactional
    public WorkflowRun startWorkflow(UUID workflowId) {
        WorkflowRun workflow = lockedWorkflow(workflowId);
        if (workflow.getStatus() != WorkflowStatus.CREATED && workflow.getStatus() != WorkflowStatus.PLANNING
                && workflow.getStatus() != WorkflowStatus.REPLANNING)
            throw new InvalidRequestException("Workflow is not eligible for execution");
        if (taskRepository.countByWorkflowRunIdAndPlanVersion(workflowId, workflow.getPlanVersion()) == 0)
            throw new InvalidRequestException("Workflow has no tasks in the active plan");
        if (workflow.getStatus() == WorkflowStatus.CREATED) {
            workflowLifecycle.transition(workflow, WorkflowStatus.ANALYZING);
            workflowLifecycle.transition(workflow, WorkflowStatus.PLANNING);
        }
        workflowLifecycle.transition(workflow, WorkflowStatus.RUNNING);
        return workflow;
    }

    @Transactional
    public boolean claim(TaskExecutionRequest request) {
        return claimInternal(request.workflowId(), request.taskId(), request.planVersion(), request.attemptNumber());
    }

    @Transactional
    public boolean claim(UUID workflowId, UUID taskId, int planVersion) {
        return claimInternal(workflowId, taskId, planVersion, null);
    }

    private boolean claimInternal(UUID workflowId, UUID taskId, int planVersion, Integer attempt) {
        WorkflowRun workflow = lockedWorkflow(workflowId);
        if (workflow.getStatus() != WorkflowStatus.RUNNING || workflow.getPlanVersion() != planVersion) return false;
        WorkflowTask task = taskRepository.findWithLockById(taskId).orElse(null);
        if (task == null || !task.getWorkflowRunId().equals(workflowId) || task.getPlanVersion() != planVersion) return false;
        if (attempt != null && task.getAttemptCount() + 1 != attempt) return false;
        boolean prerequisites = dependencyRepository.countIncompletePrerequisites(workflowId, taskId, planVersion, TaskStatus.SUCCEEDED) == 0;
        if (!entryGate.evaluate(workflow.getStatus(), task.getStatus(), prerequisites, task.getAttemptCount(),
                task.getMaxRetries(), task.isApprovalRequired(), task.getRiskLevel()).allowed()) return false;
        if (task.getStatus() != TaskStatus.READY) taskLifecycle.transition(task, TaskStatus.READY);
        taskLifecycle.transition(task, TaskStatus.RUNNING);
        return true;
    }

    @Transactional
    public boolean recordResult(TaskExecutionResult result, TaskExecutionRequest request) {
        if (result == null || request == null || !result.workflowId().equals(request.workflowId())
                || !result.taskId().equals(request.taskId()) || result.planVersion() != request.planVersion()
                || result.attemptNumber() != request.attemptNumber()) return false;
        return recordInternal(result);
    }

    @Transactional
    public boolean recordResult(TaskExecutionResult result) {
        return recordInternal(result);
    }

    private boolean recordInternal(TaskExecutionResult result) {
        if (result == null) return false;
        WorkflowRun workflow = lockedWorkflow(result.workflowId());
        if (workflow.getStatus() != WorkflowStatus.RUNNING || workflow.getPlanVersion() != result.planVersion()) return false;
        WorkflowTask task = taskRepository.findWithLockById(result.taskId()).orElse(null);
        if (task == null || !task.getWorkflowRunId().equals(result.workflowId()) || task.getPlanVersion() != result.planVersion()
                || task.getStatus() != TaskStatus.RUNNING || task.getAttemptCount() != result.attemptNumber()) return false;
        boolean success = result.outcome() == ExecutionOutcome.SUCCEEDED;
        if (success && !exitGate.evaluate(result, workflow.getPlanVersion()).allowed()) return false;
        task.setOutputContext(result.outputContext().isEmpty() ? null : ExecutionOutputCodec.encode(result.outputContext()));
        String reason = success ? null : (result.sanitizedFailureReason() == null ? "Task failed" : result.sanitizedFailureReason());
        task.setFailureReason(reason);
        taskLifecycle.transition(task, success ? TaskStatus.SUCCEEDED : TaskStatus.FAILED, result.completedAt());
        if (!success) {
            reconcileUnfinished(workflow, reason);
            workflowLifecycle.transition(workflow, WorkflowStatus.FAILED);
            workflow.setFailureReason(reason);
        }
        return true;
    }

    @Transactional
    public boolean finalizeWorkflowIfComplete(UUID workflowId, int planVersion) {
        WorkflowRun workflow = lockedWorkflow(workflowId);
        if (workflow.getStatus() != WorkflowStatus.RUNNING || workflow.getPlanVersion() != planVersion) return false;
        List<WorkflowTask> tasks = taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, planVersion);
        if (tasks.isEmpty() || tasks.stream().anyMatch(task -> task.getStatus() != TaskStatus.SUCCEEDED
                || task.isApprovalRequired() || task.getRiskLevel() != RiskLevel.LOW
                || ExecutionOutputCodec.decode(task.getOutputContext()).isEmpty())) return false;
        workflowLifecycle.transition(workflow, WorkflowStatus.VALIDATING);
        workflowLifecycle.transition(workflow, WorkflowStatus.COMPLETED);
        return true;
    }

    @Transactional
    public void stopWorkflow(UUID workflowId, int planVersion, String reason) {
        WorkflowRun workflow = lockedWorkflow(workflowId);
        if (workflow.getPlanVersion() == planVersion) stopInternal(workflow, reason);
    }

    @Transactional
    public void cancelWorkflow(UUID workflowId) {
        WorkflowRun workflow = lockedWorkflow(workflowId);
        if (entityManager.createQuery("select count(a) from RequirementAnalysisAttempt a where a.workflowId = :id", Long.class)
                .setParameter("id", workflowId).getSingleResult() > 0)
            throw new com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException("Synthetic cancellation is not allowed for an AI workflow");
        stopInternal(workflow, "Cancelled by user");
    }

    private void stopInternal(WorkflowRun workflow, String reason) {
        if (workflow.getStatus() != WorkflowStatus.RUNNING && workflow.getStatus() != WorkflowStatus.VALIDATING) return;
        reconcileUnfinished(workflow, reason);
        workflowLifecycle.transition(workflow, WorkflowStatus.SAFE_STOPPED);
        workflow.setFailureReason(reason);
    }

    private void reconcileUnfinished(WorkflowRun workflow, String reason) {
        // Preserve committed successes and failures; stop all unfinished work in the active plan.
        for (WorkflowTask task : taskRepository.findByWorkflowRunIdAndPlanVersion(workflow.getId(), workflow.getPlanVersion())) {
            switch (task.getStatus()) {
                case RUNNING -> {
                    task.setFailureReason(reason);
                    taskLifecycle.transition(task, TaskStatus.INVALIDATED);
                }
                case PENDING, READY, RETRY_PENDING, AWAITING_APPROVAL -> {
                    task.setFailureReason(reason);
                    taskLifecycle.transition(task, TaskStatus.BLOCKED);
                }
                default -> { }
            }
        }
    }
}
