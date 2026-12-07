package com.agenticsdlc.orchestrator.workflow.scheduler;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.exception.ResourceNotFoundException;
import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.repository.*;
import com.agenticsdlc.orchestrator.workflow.WorkflowLifecycleService;
import com.agenticsdlc.orchestrator.workflow.contracts.*;
import com.agenticsdlc.orchestrator.workflow.gates.*;
import com.agenticsdlc.orchestrator.workflow.persist.TaskExecutionPersistenceService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

@Service
public class ParallelTaskScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(ParallelTaskScheduler.class);
    private static final int WORKERS = 4;
    private final WorkflowRunRepository workflowRepository;
    private final WorkflowTaskRepository taskRepository;
    private final TaskDependencyRepository dependencyRepository;
    private final TaskExecutionPersistenceService persistence;
    private final TaskExecutor taskExecutor;
    private final EntryGateEvaluator entryGate = new EntryGateEvaluator();
    private final ExitGateEvaluator exitGate = new ExitGateEvaluator();
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(WORKERS, WORKERS, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(WORKERS), new ThreadPoolExecutor.AbortPolicy());
    private final Object coordinator = new Object();
    private final Map<UUID, Run> active = new HashMap<>();
    private final ArrayDeque<Run> readyWorkflows = new ArrayDeque<>();
    private int inFlight;
    private boolean closing;

    private static final class Run {
        final WorkflowExecutionContext context;
        final String requirement;
        final CompletableFuture<Void> completion = new CompletableFuture<>();
        int running;
        boolean queued;
        boolean stopped;
        Throwable persistenceFailure;
        Run(WorkflowExecutionContext context, String requirement) {
            this.context = context;
            this.requirement = requirement;
        }
        UUID id() { return context.workflowId(); }
    }

    public ParallelTaskScheduler(WorkflowRunRepository workflowRepository, WorkflowTaskRepository taskRepository,
                                 TaskDependencyRepository dependencyRepository, TaskExecutionPersistenceService persistence,
                                 TaskExecutor taskExecutor, WorkflowLifecycleService workflowLifecycle) {
        this.workflowRepository = workflowRepository;
        this.taskRepository = taskRepository;
        this.dependencyRepository = dependencyRepository;
        this.persistence = persistence;
        this.taskExecutor = taskExecutor;
    }

    public boolean start(UUID workflowId) {
        synchronized (coordinator) {
            if (closing) throw new InvalidRequestException("Scheduler is shutting down");
            if (active.containsKey(workflowId)) return false;
            WorkflowRun current = workflowRepository.findById(workflowId)
                    .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found"));
            if (terminal(current.getStatus())) return false;
            WorkflowRun workflow = persistence.startWorkflow(workflowId);
            Run run;
            try {
                run = new Run(new WorkflowExecutionContext(workflowId, workflow.getPlanVersion(),
                        taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, workflow.getPlanVersion()),
                        dependencyRepository.findByWorkflowRunIdAndPlanVersion(workflowId, workflow.getPlanVersion())),
                        workflow.getOriginalRequirement());
            } catch (RuntimeException failure) {
                persistence.stopWorkflow(workflowId, workflow.getPlanVersion(), "Execution context initialization failed");
                throw failure;
            }
            active.put(workflowId, run);
            try {
                advance(run);
                dispatch();
            } catch (RuntimeException failure) {
                stop(run, "Execution startup failed");
                throw failure;
            }
            return true;
        }
    }

    // A global ready-workflow queue shares worker slots fairly across active workflows.
    private void enqueue(Run run) {
        if (!run.stopped && !run.queued && run.context.hasReady()) {
            run.queued = true;
            readyWorkflows.addLast(run);
        }
    }

    private void dispatch() {
        while (!closing && inFlight < WORKERS && !readyWorkflows.isEmpty()) {
            Run run = readyWorkflows.removeFirst();
            run.queued = false;
            if (run.stopped || active.get(run.id()) != run) continue;
            try {
                UUID id = run.context.pollReady();
                if (id == null) { advance(run); continue; }
                var task = run.context.task(id);
                GateResult gate = entryGate.evaluate(WorkflowStatus.RUNNING, task.status(), true,
                        task.attempts(), task.maxRetries(), task.approvalRequired(), task.risk());
                if (!gate.allowed()) { stop(run, gate.reason()); continue; }
                TaskExecutionRequest request = new TaskExecutionRequest(run.id(), id, run.context.planVersion(),
                        task.type(), task.attempts() + 1, run.requirement, run.context.upstreamOutputs(id));
                run.running++;
                inFlight++;
                try {
                    executor.execute(() -> execute(run, request));
                } catch (RejectedExecutionException failure) {
                    run.running--;
                    inFlight--;
                    stop(run, "Executor rejected a reserved worker slot");
                    continue;
                }
                enqueue(run);
            } catch (RuntimeException failure) {
                LOG.error("Scheduling failed for workflow {}", run.id(), failure);
                stop(run, "Scheduling failed");
            }
        }
    }

    private void execute(Run run, TaskExecutionRequest request) {
        TaskExecutionResult result = null;
        String error = null;
        try {
            if (!persistence.claim(request)) {
                error = "Task claim rejected";
            } else {
                try {
                    result = taskExecutor.execute(request);
                    if (!matches(request, result)) {
                        result = failure(request, FailureCategory.VALIDATION, "Executor returned an invalid identity");
                    } else if (result.outcome() == ExecutionOutcome.SUCCEEDED) {
                        GateResult gate = exitGate.evaluate(result, request.planVersion());
                        if (!gate.allowed()) result = failure(request, FailureCategory.VALIDATION, gate.reason());
                    }
                } catch (RuntimeException failure) {
                    result = failure(request, FailureCategory.EXECUTION, "Task execution failed");
                }
            }
        } catch (RuntimeException failure) {
            LOG.error("Task claim failed for workflow {}", run.id(), failure);
            error = "Task claim failed";
        } finally {
            synchronized (coordinator) {
                run.running--;
                inFlight--;
                try {
                    if (!run.stopped) {
                        if (error != null || result == null) {
                            stop(run, error == null ? "Task produced no result" : error);
                        } else if (!persistence.recordResult(result, request)) {
                            stop(run, "Task result rejected by persisted state");
                        } else if (result.outcome() == ExecutionOutcome.SUCCEEDED) {
                            run.context.markSucceeded(request.taskId(), result.outputContext());
                        } else {
                            // The failure transaction already reconciled every unfinished task.
                            run.stopped = true;
                        }
                    }
                    advance(run);
                } catch (RuntimeException failure) {
                    LOG.error("Completion processing failed for workflow {}", run.id(), failure);
                    stop(run, "Completion processing failed");
                } finally {
                    finishIfDrained(run);
                    dispatch();
                }
            }
        }
    }

    private static boolean matches(TaskExecutionRequest request, TaskExecutionResult result) {
        return result != null && request.workflowId().equals(result.workflowId())
                && request.taskId().equals(result.taskId()) && request.planVersion() == result.planVersion()
                && request.attemptNumber() == result.attemptNumber();
    }

    private static TaskExecutionResult failure(TaskExecutionRequest request, FailureCategory category, String reason) {
        Instant now = Instant.now();
        return new TaskExecutionResult(request.workflowId(), request.taskId(), request.planVersion(),
                request.attemptNumber(), ExecutionOutcome.FAILED, Map.of(), category, reason, now, now, List.of());
    }

    private void advance(Run run) {
        if (!run.stopped && run.running == 0) {
            if (run.context.allSucceeded()) {
                if (persistence.finalizeWorkflowIfComplete(run.id(), run.context.planVersion())) run.stopped = true;
                else stop(run, "Final persisted validation failed");
            } else if (!run.context.hasReady()) {
                stop(run, "No executable tasks remain");
            }
        }
        enqueue(run);
        finishIfDrained(run);
    }

    private void stop(Run run, String reason) {
        if (!run.stopped) {
            run.stopped = true;
            try {
                persistence.stopWorkflow(run.id(), run.context.planVersion(), reason);
            } catch (RuntimeException failure) {
                run.persistenceFailure = failure;
                LOG.error("Cannot persist safe-stop for workflow {}; restart reconciliation required", run.id(), failure);
            }
        }
        finishIfDrained(run);
    }

    private void finishIfDrained(Run run) {
        if (!run.stopped || run.running != 0 || !active.remove(run.id(), run)) return;
        if (run.queued) readyWorkflows.remove(run);
        if (run.persistenceFailure != null) run.completion.completeExceptionally(run.persistenceFailure);
        else run.completion.complete(null);
    }

    public void awaitCompletion(UUID workflowId, long timeoutMillis) throws InterruptedException, TimeoutException {
        CompletableFuture<Void> signal;
        synchronized (coordinator) {
            Run run = active.get(workflowId);
            if (run == null) {
                WorkflowRun workflow = workflowRepository.findById(workflowId)
                        .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found"));
                if (terminal(workflow.getStatus())) return;
                throw new TimeoutException("Workflow has no active execution or terminal state");
            }
            signal = run.completion;
        }
        try {
            signal.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (ExecutionException failure) {
            throw new IllegalStateException("Workflow reconciliation failed", failure.getCause());
        }
    }

    private static boolean terminal(WorkflowStatus status) {
        return status == WorkflowStatus.COMPLETED || status == WorkflowStatus.FAILED
                || status == WorkflowStatus.SAFE_STOPPED || status == WorkflowStatus.REJECTED;
    }

    public ExecutionProgressResponse progress(UUID workflowId) {
        WorkflowRun workflow = workflowRepository.findById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found"));
        Map<UUID, TaskStatus> statuses = new HashMap<>();
        for (WorkflowTask task : taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, workflow.getPlanVersion()))
            statuses.put(task.getId(), task.getStatus());
        return new ExecutionProgressResponse(workflowId, workflow.getPlanVersion(), Map.copyOf(statuses), workflow.getStatus().name());
    }

    public void cancel(UUID workflowId) {
        synchronized (coordinator) {
            Run run = active.get(workflowId);
            if (run != null) {
                stop(run, "Cancelled by user");
                if (run.persistenceFailure != null) throw new IllegalStateException("Cancellation could not be persisted", run.persistenceFailure);
            } else persistence.cancelWorkflow(workflowId);
            dispatch();
        }
    }

    int activeExecutionCount() { synchronized (coordinator) { return active.size(); } }

    @PreDestroy
    public void shutdown() {
        synchronized (coordinator) {
            closing = true;
            for (Run run : List.copyOf(active.values())) stop(run, "Scheduler shutdown");
            executor.shutdown();
        }
        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException failure) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
