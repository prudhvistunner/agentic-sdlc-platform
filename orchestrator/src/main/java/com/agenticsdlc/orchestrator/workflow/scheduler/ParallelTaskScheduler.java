package com.agenticsdlc.orchestrator.workflow.scheduler;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.exception.ResourceNotFoundException;
import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.WorkflowRun;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import com.agenticsdlc.orchestrator.repository.TaskDependencyRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import com.agenticsdlc.orchestrator.workflow.WorkflowLifecycleService;
import com.agenticsdlc.orchestrator.workflow.contracts.ExecutionOutcome;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutionRequest;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutionResult;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutor;
import com.agenticsdlc.orchestrator.workflow.gates.EntryGateEvaluator;
import com.agenticsdlc.orchestrator.workflow.gates.ExitGateEvaluator;
import com.agenticsdlc.orchestrator.workflow.gates.GateResult;
import com.agenticsdlc.orchestrator.workflow.persist.TaskExecutionPersistenceService;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

@Service
public class ParallelTaskScheduler {

    private final WorkflowRunRepository workflowRepository;
    private final WorkflowTaskRepository taskRepository;
    private final TaskDependencyRepository dependencyRepository;
    private final TaskExecutionPersistenceService persistenceService;
    private final TaskExecutor taskExecutor;
    private final WorkflowLifecycleService workflowLifecycle;
    private final EntryGateEvaluator entryGate = new EntryGateEvaluator();
    private final ExitGateEvaluator exitGate = new ExitGateEvaluator();
    private final ThreadPoolExecutor executor;
    private final Set<UUID> activeWorkflows = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Map<UUID, Future<?>>> futures = new ConcurrentHashMap<>();

    public ParallelTaskScheduler(WorkflowRunRepository workflowRepository,
                                 WorkflowTaskRepository taskRepository,
                                 TaskDependencyRepository dependencyRepository,
                                 TaskExecutionPersistenceService persistenceService,
                                 TaskExecutor taskExecutor,
                                 WorkflowLifecycleService workflowLifecycle) {
        this.workflowRepository = workflowRepository;
        this.taskRepository = taskRepository;
        this.dependencyRepository = dependencyRepository;
        this.persistenceService = persistenceService;
        this.taskExecutor = taskExecutor;
        this.workflowLifecycle = workflowLifecycle;
        this.executor = new ThreadPoolExecutor(4, 4, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(100), new ThreadPoolExecutor.AbortPolicy());
        this.executor.prestartAllCoreThreads();
    }

    public boolean start(UUID workflowId) {
        synchronized (activeWorkflows) {
            if (!activeWorkflows.add(workflowId)) return false;
        }

        boolean transitionedToRunning = false;
        try {
            WorkflowRun workflow = workflowRepository.findById(workflowId)
                    .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found"));

            if (workflow.getStatus() == WorkflowStatus.RUNNING
                    || workflow.getStatus() == WorkflowStatus.VALIDATING) {
                throw new InvalidRequestException("Workflow execution is already active");
            }

            List<WorkflowTask> activeTasks = taskRepository.findByWorkflowRunIdAndPlanVersion(
                    workflowId, workflow.getPlanVersion());
            if (activeTasks.isEmpty()) {
                throw new InvalidRequestException("Workflow has no tasks in the active plan");
            }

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
            transitionedToRunning = true;

            workflowRepository.save(workflow);
            scheduleReadyTasks(workflowId, workflow.getPlanVersion());
            return true;
        } catch (RuntimeException exception) {
            if (transitionedToRunning) {
                WorkflowRun runningWorkflow = workflowRepository.findById(workflowId).orElse(null);
                if (runningWorkflow != null && runningWorkflow.getStatus() == WorkflowStatus.RUNNING) {
                    workflowLifecycle.transition(runningWorkflow, WorkflowStatus.SAFE_STOPPED);
                    workflowRepository.save(runningWorkflow);
                }
            }
            activeWorkflows.remove(workflowId);
            futures.remove(workflowId);
            throw exception;
        }
    }

    private void scheduleReadyTasks(UUID workflowId, int planVersion) {
        List<WorkflowTask> tasks = taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, planVersion);
        List<com.agenticsdlc.orchestrator.model.TaskDependency> dependencies =
                dependencyRepository.findByWorkflowRunIdAndPlanVersion(workflowId, planVersion);

        for (WorkflowTask task : tasks) {
            if (task.getStatus() != TaskStatus.PENDING && task.getStatus() != TaskStatus.READY
                    && task.getStatus() != TaskStatus.RETRY_PENDING) continue;
            boolean prerequisitesSucceeded = dependencies.stream()
                    .filter(dependency -> dependency.getTaskId().equals(task.getId()))
                    .allMatch(dependency -> taskRepository.findById(dependency.getDependsOnTaskId())
                            .map(parent -> parent.getStatus() == TaskStatus.SUCCEEDED).orElse(false));
            if (!prerequisitesSucceeded) continue;

            WorkflowRun workflow = workflowRepository.findById(workflowId).orElse(null);
            GateResult entry = entryGate.evaluate(workflow == null ? null : workflow.getStatus(),
                    task.getStatus(), prerequisitesSucceeded, task.getAttemptCount(),
                    task.getMaxRetries(), task.isApprovalRequired(), task.getRiskLevel());
            if (!entry.allowed()) {
                persistenceService.blockTaskAndDownstream(workflowId, planVersion,
                        task.getId(), entry.reason());
                cleanupWorkflowExecution(workflowId);
                continue;
            }

            if (!persistenceService.claim(workflowId, task.getId(), planVersion)) continue;
            WorkflowTask claimed = taskRepository.findById(task.getId()).orElse(task);
            Map<String, String> upstream = upstreamOutputs(dependencies, claimed);
            TaskExecutionRequest request = new TaskExecutionRequest(workflowId, claimed.getId(), planVersion,
                    claimed.getTaskType(), claimed.getAttemptCount(),
                    workflow == null ? "" : workflow.getOriginalRequirement(), upstream);

            Future<?> future;
            try {
                future = executor.submit(() -> executeAndRecord(request, planVersion));
            } catch (RuntimeException rejected) {
                persistenceService.recordResult(new TaskExecutionResult(workflowId, task.getId(), planVersion,
                        claimed.getAttemptCount(), ExecutionOutcome.FAILED, Map.of(),
                        com.agenticsdlc.orchestrator.workflow.contracts.FailureCategory.INFRASTRUCTURE,
                        "Execution queue rejected task", Instant.now(), Instant.now(), List.of()));
                continue;
            }
            futures.computeIfAbsent(workflowId, key -> new ConcurrentHashMap<>()).put(task.getId(), future);
            if (!activeWorkflows.contains(workflowId)) {
                futures.remove(workflowId);
            }
        }
    }

    private void executeAndRecord(TaskExecutionRequest request, int planVersion) {
        TaskExecutionResult result;
        try {
            result = taskExecutor.execute(request);
        } catch (RuntimeException exception) {
            Instant now = Instant.now();
            result = new TaskExecutionResult(request.workflowId(), request.taskId(), request.planVersion(),
                    request.attemptNumber(), ExecutionOutcome.FAILED, Map.of(),
                    com.agenticsdlc.orchestrator.workflow.contracts.FailureCategory.EXECUTION,
                    "Synthetic task execution failed", now, now, List.of());
        }

        GateResult exit = exitGate.evaluate(result, planVersion);
        if (!exit.allowed() && result.outcome() == ExecutionOutcome.SUCCEEDED) {
            Instant now = Instant.now();
            result = new TaskExecutionResult(result.workflowId(), result.taskId(), result.planVersion(),
                    result.attemptNumber(), ExecutionOutcome.FAILED, result.outputContext(),
                    com.agenticsdlc.orchestrator.workflow.contracts.FailureCategory.VALIDATION,
                    exit.reason(), result.startedAt(), now, result.artifactReferences());
        }

        boolean recorded = persistenceService.recordResult(result);
        if (recorded && result.outcome() == ExecutionOutcome.SUCCEEDED) {
            WorkflowRun workflow = workflowRepository.findById(request.workflowId()).orElse(null);
            if (workflow != null && workflow.getStatus() == WorkflowStatus.RUNNING) {
                scheduleReadyTasks(request.workflowId(), planVersion);
            }
        }

        WorkflowRun workflow = workflowRepository.findById(request.workflowId()).orElse(null);
        if (workflow != null && (workflow.getStatus() == WorkflowStatus.COMPLETED
                || workflow.getStatus() == WorkflowStatus.FAILED
                || workflow.getStatus() == WorkflowStatus.SAFE_STOPPED
                || workflow.getStatus() == WorkflowStatus.REJECTED)) {
            cleanupWorkflowExecution(request.workflowId());
        }

        Map<UUID, Future<?>> workflowFutures = futures.get(request.workflowId());
        if (workflowFutures != null) workflowFutures.remove(request.taskId());
    }

    private Map<String, String> upstreamOutputs(List<com.agenticsdlc.orchestrator.model.TaskDependency> dependencies,
                                                 WorkflowTask task) {
        Map<String, String> output = new HashMap<>();
        for (com.agenticsdlc.orchestrator.model.TaskDependency dependency : dependencies) {
            if (dependency.getTaskId().equals(task.getId())) {
                taskRepository.findById(dependency.getDependsOnTaskId())
                        .ifPresent(parent -> output.put(parent.getId().toString(),
                                parent.getOutputContext() == null ? "" : parent.getOutputContext()));
            }
        }
        return Map.copyOf(output);
    }

    public ExecutionProgressResponse progress(UUID workflowId) {
        WorkflowRun workflow = workflowRepository.findById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found"));
        Map<UUID, TaskStatus> statuses = new HashMap<>();
        for (WorkflowTask task : taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, workflow.getPlanVersion())) {
            statuses.put(task.getId(), task.getStatus());
        }
        return new ExecutionProgressResponse(workflowId, workflow.getPlanVersion(),
                Map.copyOf(statuses), workflow.getStatus().name());
    }

    private void cleanupWorkflowExecution(UUID workflowId) {
        futures.remove(workflowId);
        activeWorkflows.remove(workflowId);
    }

    public void cancel(UUID workflowId) {
        Map<UUID, Future<?>> workflowFutures = futures.remove(workflowId);
        if (workflowFutures != null) workflowFutures.values().forEach(future -> future.cancel(true));
        cleanupWorkflowExecution(workflowId);
        workflowRepository.findById(workflowId).ifPresent(workflow -> {
            if (workflow.getStatus() == WorkflowStatus.RUNNING) {
                workflowLifecycle.transition(workflow, WorkflowStatus.SAFE_STOPPED);
                workflowRepository.save(workflow);
            }
        });
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException exception) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
