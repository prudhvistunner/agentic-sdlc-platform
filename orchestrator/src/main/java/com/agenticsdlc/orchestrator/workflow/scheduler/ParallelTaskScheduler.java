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
    private final Map<UUID, WorkflowExecutionContext> executionContexts = new ConcurrentHashMap<>();
    private final Map<UUID, Object> coordinatorLocks = new ConcurrentHashMap<>();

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
        Object coordinatorLock = coordinatorLocks.computeIfAbsent(workflowId, key -> new Object());
        synchronized (coordinatorLock) {
            if (!activeWorkflows.add(workflowId)) return false;

            try {
                WorkflowRun workflow = persistenceService.startWorkflow(workflowId);
                List<WorkflowTask> activeTasks = taskRepository.findByWorkflowRunIdAndPlanVersion(
                        workflowId, workflow.getPlanVersion());
                List<com.agenticsdlc.orchestrator.model.TaskDependency> dependencies =
                        dependencyRepository.findByWorkflowRunIdAndPlanVersion(
                                workflowId, workflow.getPlanVersion());
                WorkflowExecutionContext context = new WorkflowExecutionContext(
                        workflowId, workflow.getPlanVersion(), activeTasks, dependencies);
                executionContexts.put(workflowId, context);
                scheduleReadyTasks(workflowId, workflow.getPlanVersion());
                return true;
            } catch (RuntimeException exception) {
                activeWorkflows.remove(workflowId);
                executionContexts.remove(workflowId);
                futures.remove(workflowId);
                throw exception;
            }
        }
    }

    private void scheduleReadyTasks(UUID workflowId, int planVersion) {
        Object coordinatorLock = coordinatorLocks.computeIfAbsent(workflowId, key -> new Object());
        synchronized (coordinatorLock) {
            WorkflowExecutionContext context = executionContexts.get(workflowId);
            if (context == null || !activeWorkflows.contains(workflowId)) return;

            WorkflowRun workflow = workflowRepository.findById(workflowId).orElse(null);
            if (workflow == null || workflow.getStatus() != WorkflowStatus.RUNNING) return;

            while (true) {
                UUID taskId = context.pollReady();
                if (taskId == null) break;
                WorkflowTask task = context.task(taskId);
                if (task == null) continue;

                GateResult entry = entryGate.evaluate(workflow.getStatus(), task.getStatus(), true,
                        task.getAttemptCount(), task.getMaxRetries(), task.isApprovalRequired(), task.getRiskLevel());
                if (!entry.allowed()) {
                    persistenceService.blockTaskAndDownstream(workflowId, planVersion,
                            taskId, entry.reason());
                    cleanupWorkflowExecution(workflowId);
                    return;
                }

                TaskExecutionRequest request = new TaskExecutionRequest(workflowId, taskId, planVersion,
                        task.getTaskType(), task.getAttemptCount() + 1,
                        workflow.getOriginalRequirement(), context.upstreamOutputs(taskId));

                Future<?> future;
                try {
                    future = executor.submit(() -> executeAndRecord(request, planVersion));
                } catch (RuntimeException rejected) {
                    context.returnReady(taskId);
                    break;
                }
                futures.computeIfAbsent(workflowId, key -> new ConcurrentHashMap<>())
                        .put(taskId, future);
            }
        }
    }

    private void executeAndRecord(TaskExecutionRequest request, int planVersion) {
        if (!persistenceService.claim(request.workflowId(), request.taskId(), planVersion)) {
            WorkflowExecutionContext context = executionContexts.get(request.workflowId());
            if (context != null) context.returnReady(request.taskId());
            return;
        }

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
        Object coordinatorLock = coordinatorLocks.computeIfAbsent(request.workflowId(), key -> new Object());
        synchronized (coordinatorLock) {
            Map<UUID, Future<?>> workflowFutures = futures.get(request.workflowId());
            if (workflowFutures != null) workflowFutures.remove(request.taskId());

            WorkflowExecutionContext context = executionContexts.get(request.workflowId());
            if (recorded && context != null) {
                if (result.outcome() == ExecutionOutcome.SUCCEEDED) {
                    List<UUID> newlyReady = context.markSucceeded(request.taskId(), result.outputContext());
                    persistenceService.releaseReadyTaskIds(request.workflowId(), planVersion,
                            new java.util.HashSet<>(newlyReady));
                    scheduleReadyTasks(request.workflowId(), planVersion);
                } else {
                    List<UUID> blocked = context.markFailed(request.taskId());
                    persistenceService.blockTaskIdsAndFailWorkflow(request.workflowId(), planVersion,
                            new java.util.HashSet<>(blocked), result.sanitizedFailureReason());
                    cleanupWorkflowExecution(request.workflowId());
                }
            }

            WorkflowRun workflow = workflowRepository.findById(request.workflowId()).orElse(null);
            if (workflow != null && workflow.getStatus() == WorkflowStatus.COMPLETED) {
                cleanupWorkflowExecution(request.workflowId());
            }
        }
    }

    public void awaitCompletion(UUID workflowId, long timeoutMillis) throws InterruptedException, java.util.concurrent.TimeoutException, java.util.concurrent.ExecutionException {
        Map<UUID, Future<?>> snapshot = futures.getOrDefault(workflowId, Map.of());
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        for (Future<?> future : snapshot.values()) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw new java.util.concurrent.TimeoutException("Workflow did not finish");
            future.get(remaining, java.util.concurrent.TimeUnit.NANOSECONDS);
        }
        ExecutionProgressResponse progress = progress(workflowId);
        if (!progress.workflowStatus().equals("COMPLETED")
                && !progress.workflowStatus().equals("FAILED")
                && !progress.workflowStatus().equals("SAFE_STOPPED")
                && !progress.workflowStatus().equals("REJECTED")) {
            throw new java.util.concurrent.TimeoutException("Workflow did not reach a terminal state");
        }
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
