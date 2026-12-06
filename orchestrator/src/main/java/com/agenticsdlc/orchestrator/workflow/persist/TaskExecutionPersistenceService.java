package com.agenticsdlc.orchestrator.workflow.persist;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.exception.ResourceNotFoundException;
import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.WorkflowRun;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import com.agenticsdlc.orchestrator.repository.TaskDependencyRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import com.agenticsdlc.orchestrator.workflow.TaskLifecycleService;
import com.agenticsdlc.orchestrator.workflow.WorkflowLifecycleService;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutionResult;
import com.agenticsdlc.orchestrator.model.RiskLevel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;

@Service
public class TaskExecutionPersistenceService {

    private final WorkflowTaskRepository taskRepository;
    private final WorkflowRunRepository workflowRepository;
    private final TaskDependencyRepository dependencyRepository;
    private final TaskLifecycleService taskLifecycle;
    private final WorkflowLifecycleService workflowLifecycle;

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

    @Transactional
    public boolean claim(UUID workflowId, UUID taskId, int planVersion) {
        WorkflowRun workflow = workflowRepository.findWithLockById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found"));
        if (workflow.getStatus() != WorkflowStatus.RUNNING) return false;
        if (workflow.getPlanVersion() != planVersion) return false;

        WorkflowTask task = taskRepository.findWithLockById(taskId)
                .orElseThrow(() -> new InvalidRequestException("Task " + taskId + " was not found"));
        if (!task.getWorkflowRunId().equals(workflowId) || task.getPlanVersion() != planVersion) return false;
        if (task.getStatus() != TaskStatus.PENDING && task.getStatus() != TaskStatus.READY
                && task.getStatus() != TaskStatus.RETRY_PENDING) return false;

        if (task.getStatus() == TaskStatus.PENDING) taskLifecycle.transition(task, TaskStatus.READY);
        taskLifecycle.transition(task, TaskStatus.RUNNING);
        return true;
    }

    @Transactional
    public boolean recordResult(TaskExecutionResult result) {
        WorkflowTask task = taskRepository.findWithLockById(result.taskId())
                .orElseThrow(() -> new ResourceNotFoundException("Task " + result.taskId() + " was not found"));
        if (!task.getWorkflowRunId().equals(result.workflowId()) || task.getPlanVersion() != result.planVersion()) {
            return false;
        }
        if (task.getStatus() != TaskStatus.RUNNING || task.getAttemptCount() != result.attemptNumber()) {
            return false;
        }

        task.setOutputContext(result.outputContext().isEmpty() ? null
                : result.outputContext().entrySet().stream()
                        .map(entry -> entry.getKey() + "=" + entry.getValue())
                        .reduce((left, right) -> left + "\n" + right).orElse(null));
        task.setFailureReason(result.sanitizedFailureReason());
        taskLifecycle.transition(task,
                result.outcome() == com.agenticsdlc.orchestrator.workflow.contracts.ExecutionOutcome.SUCCEEDED
                        ? TaskStatus.SUCCEEDED : TaskStatus.FAILED,
                result.completedAt());

        if (result.outcome() == com.agenticsdlc.orchestrator.workflow.contracts.ExecutionOutcome.SUCCEEDED) {
            releaseReadyDependents(task.getWorkflowRunId(), task.getPlanVersion(), task.getId());
            finalizeWorkflowIfComplete(task.getWorkflowRunId(), task.getPlanVersion());
        } else {
            blockDownstream(task.getWorkflowRunId(), task.getPlanVersion(), task.getId());
            markWorkflowFailed(task.getWorkflowRunId(), result.sanitizedFailureReason());
        }
        return true;
    }

    @Transactional
    public boolean finalizeWorkflowIfComplete(UUID workflowId, int planVersion) {
        WorkflowRun workflow = workflowRepository.findWithLockById(workflowId).orElse(null);
        if (workflow == null || workflow.getStatus() != WorkflowStatus.RUNNING
                || workflow.getPlanVersion() != planVersion) return false;

        List<WorkflowTask> tasks = taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, planVersion);
        if (tasks.isEmpty()) return false;

        boolean allSucceeded = tasks.stream().allMatch(task -> {
            if (task.getStatus() != TaskStatus.SUCCEEDED) return false;
            if (task.isApprovalRequired()) return false;
            if (task.getRiskLevel() == RiskLevel.HIGH || task.getRiskLevel() == RiskLevel.CRITICAL) return false;
            return task.getOutputContext() != null && !task.getOutputContext().isBlank();
        });
        if (!allSucceeded) return false;

        workflowLifecycle.transition(workflow, WorkflowStatus.VALIDATING);
        workflowLifecycle.transition(workflow, WorkflowStatus.COMPLETED);
        return true;
    }

    private void releaseReadyDependents(UUID workflowId, int planVersion, UUID completedTaskId) {
        List<com.agenticsdlc.orchestrator.model.TaskDependency> dependencies =
                dependencyRepository.findByWorkflowRunIdAndPlanVersion(workflowId, planVersion);
        for (com.agenticsdlc.orchestrator.model.TaskDependency dependency : dependencies) {
            if (!dependency.getDependsOnTaskId().equals(completedTaskId)) continue;
            WorkflowTask dependent = taskRepository.findById(dependency.getTaskId()).orElse(null);
            if (dependent == null || dependent.getStatus() != TaskStatus.PENDING
                    && dependent.getStatus() != TaskStatus.READY) continue;
            boolean prerequisitesSucceeded = dependencies.stream()
                    .filter(candidate -> candidate.getTaskId().equals(dependent.getId()))
                    .allMatch(candidate -> taskRepository.findById(candidate.getDependsOnTaskId())
                            .map(parent -> parent.getStatus() == TaskStatus.SUCCEEDED).orElse(false));
            if (prerequisitesSucceeded) {
                taskLifecycle.transition(dependent, TaskStatus.READY);
            }
        }
    }

    @Transactional
    public void blockTaskAndDownstream(UUID workflowId, int planVersion, UUID failedTaskId, String reason) {
        blockDownstream(workflowId, planVersion, failedTaskId);
        WorkflowTask root = taskRepository.findById(failedTaskId).orElse(null);
        if (root != null) root.setFailureReason(reason);
        markWorkflowSafeStopped(workflowId);
    }

    private void markWorkflowSafeStopped(UUID workflowId) {
        WorkflowRun workflow = workflowRepository.findWithLockById(workflowId).orElse(null);
        if (workflow != null && workflow.getStatus() == WorkflowStatus.RUNNING) {
            workflowLifecycle.transition(workflow, WorkflowStatus.SAFE_STOPPED);
            workflow.setFailureReason("Synthetic execution blocked by entry or policy gate");
        }
    }

    private void blockDownstream(UUID workflowId, int planVersion, UUID failedTaskId) {
        ArrayDeque<UUID> pending = new ArrayDeque<>();
        pending.add(failedTaskId);
        while (!pending.isEmpty()) {
            UUID parentId = pending.removeFirst();
            for (com.agenticsdlc.orchestrator.model.TaskDependency dependency :
                    dependencyRepository.findByWorkflowRunIdAndPlanVersion(workflowId, planVersion)) {
                if (!dependency.getDependsOnTaskId().equals(parentId)) continue;
                WorkflowTask child = taskRepository.findById(dependency.getTaskId()).orElse(null);
                if (child != null && child.getStatus() != TaskStatus.SUCCEEDED
                        && child.getStatus() != TaskStatus.FAILED
                        && child.getStatus() != TaskStatus.ROLLED_BACK
                        && child.getStatus() != TaskStatus.SKIPPED
                        && child.getStatus() != TaskStatus.BLOCKED) {
                    taskLifecycle.transition(child, TaskStatus.BLOCKED);
                    pending.addLast(child.getId());
                }
            }
        }
    }

    private void markWorkflowFailed(UUID workflowId, String reason) {
        WorkflowRun workflow = workflowRepository.findWithLockById(workflowId).orElse(null);
        if (workflow != null && workflow.getStatus() != WorkflowStatus.FAILED
                && workflow.getStatus() != WorkflowStatus.SAFE_STOPPED) {
            workflowLifecycle.transition(workflow, WorkflowStatus.FAILED);
            workflow.setFailureReason(reason);
        }
    }
}
