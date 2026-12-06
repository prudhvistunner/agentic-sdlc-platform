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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;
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
    public WorkflowRun startWorkflow(UUID workflowId) {
        WorkflowRun workflow = workflowRepository.findWithLockById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found"));
        if (workflow.getStatus() == WorkflowStatus.RUNNING || workflow.getStatus() == WorkflowStatus.VALIDATING) {
            throw new InvalidRequestException("Workflow execution is already active");
        }
        List<WorkflowTask> tasks = taskRepository.findByWorkflowRunIdAndPlanVersion(
                workflowId, workflow.getPlanVersion());
        if (tasks.isEmpty()) throw new InvalidRequestException("Workflow has no tasks in the active plan");

        if (workflow.getStatus() == WorkflowStatus.CREATED) {
            workflowLifecycle.transition(workflow, WorkflowStatus.ANALYZING);
            workflowLifecycle.transition(workflow, WorkflowStatus.PLANNING);
            workflowLifecycle.transition(workflow, WorkflowStatus.RUNNING);
        } else if (workflow.getStatus() == WorkflowStatus.PLANNING
                || workflow.getStatus() == WorkflowStatus.REPLANNING) {
            workflowLifecycle.transition(workflow, WorkflowStatus.RUNNING);
        } else {
            throw new InvalidRequestException("Workflow is not eligible for execution");
        }
        return workflow;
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
        WorkflowRun workflow = workflowRepository.findWithLockById(result.workflowId())
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + result.workflowId() + " was not found"));
        if (workflow.getPlanVersion() != result.planVersion()
                || workflow.getStatus() != WorkflowStatus.RUNNING) return false;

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
            finalizeWorkflowIfComplete(task.getWorkflowRunId(), task.getPlanVersion());
        } else {
            if (workflow.getStatus() == WorkflowStatus.RUNNING) {
                workflowLifecycle.transition(workflow, WorkflowStatus.FAILED);
                workflow.setFailureReason(result.sanitizedFailureReason());
            }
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

    @Transactional
    public void releaseReadyTaskIds(UUID workflowId, int planVersion, Set<UUID> taskIds) {
        WorkflowRun workflow = workflowRepository.findWithLockById(workflowId).orElse(null);
        if (workflow == null || workflow.getStatus() != WorkflowStatus.RUNNING
                || workflow.getPlanVersion() != planVersion || taskIds.isEmpty()) return;
        for (WorkflowTask task : taskRepository.findAllById(taskIds)) {
            if (task.getWorkflowRunId().equals(workflowId)
                    && task.getPlanVersion() == planVersion
                    && (task.getStatus() == TaskStatus.PENDING
                            || task.getStatus() == TaskStatus.READY
                            || task.getStatus() == TaskStatus.RETRY_PENDING)) {
                taskLifecycle.transition(task, TaskStatus.READY);
            }
        }
    }

    @Transactional
    public void blockTaskIdsAndFailWorkflow(UUID workflowId, int planVersion,
                                            Set<UUID> taskIds, String reason) {
        WorkflowRun workflow = workflowRepository.findWithLockById(workflowId).orElse(null);
        if (workflow == null || workflow.getPlanVersion() != planVersion) return;
        for (WorkflowTask task : taskRepository.findAllById(taskIds)) {
            if (task.getWorkflowRunId().equals(workflowId)
                    && task.getPlanVersion() == planVersion
                    && task.getStatus() != TaskStatus.SUCCEEDED
                    && task.getStatus() != TaskStatus.FAILED
                    && task.getStatus() != TaskStatus.BLOCKED
                    && task.getStatus() != TaskStatus.ROLLED_BACK
                    && task.getStatus() != TaskStatus.SKIPPED) {
                task.setFailureReason(reason);
                taskLifecycle.transition(task, TaskStatus.BLOCKED);
            }
        }
        if (workflow.getStatus() == WorkflowStatus.RUNNING) {
            workflowLifecycle.transition(workflow, WorkflowStatus.FAILED);
            workflow.setFailureReason(reason);
        }
    }

    @Transactional
    public void blockTaskAndDownstream(UUID workflowId, int planVersion, UUID failedTaskId, String reason) {
        WorkflowRun workflow = workflowRepository.findWithLockById(workflowId).orElse(null);
        if (workflow == null || workflow.getPlanVersion() != planVersion) return;

        List<com.agenticsdlc.orchestrator.model.TaskDependency> dependencies =
                dependencyRepository.findByWorkflowRunIdAndPlanVersion(workflowId, planVersion);
        Map<UUID, java.util.Set<UUID>> downstream = new java.util.HashMap<>();
        for (com.agenticsdlc.orchestrator.model.TaskDependency dependency : dependencies) {
            downstream.computeIfAbsent(dependency.getDependsOnTaskId(), key -> new HashSet<>())
                    .add(dependency.getTaskId());
        }
        ArrayDeque<UUID> pending = new ArrayDeque<>();
        HashSet<UUID> blockedIds = new HashSet<>();
        pending.add(failedTaskId);
        while (!pending.isEmpty()) {
            UUID taskId = pending.removeFirst();
            if (!blockedIds.add(taskId)) continue;
            pending.addAll(downstream.getOrDefault(taskId, Set.of()));
        }

        for (WorkflowTask task : taskRepository.findAllById(blockedIds)) {
            if (task.getStatus() != TaskStatus.SUCCEEDED && task.getStatus() != TaskStatus.BLOCKED) {
                task.setFailureReason(reason);
                if (task.getStatus() == TaskStatus.PENDING || task.getStatus() == TaskStatus.READY
                        || task.getStatus() == TaskStatus.RETRY_PENDING) {
                    taskLifecycle.transition(task, TaskStatus.BLOCKED);
                }
            }
        }
        if (workflow.getStatus() == WorkflowStatus.RUNNING) {
            workflowLifecycle.transition(workflow, WorkflowStatus.SAFE_STOPPED);
            workflow.setFailureReason("Synthetic execution blocked by entry or policy gate");
        }
    }

}
