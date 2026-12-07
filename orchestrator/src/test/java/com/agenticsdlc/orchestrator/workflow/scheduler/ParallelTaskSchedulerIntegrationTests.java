package com.agenticsdlc.orchestrator.workflow.scheduler;

import com.agenticsdlc.orchestrator.dto.CreateWorkflowRequest;
import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.TaskType;
import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.workflow.persist.RestartReconciliationService;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.service.WorkflowService;
import com.agenticsdlc.orchestrator.workflow.contracts.ExecutionOutcome;
import com.agenticsdlc.orchestrator.workflow.contracts.FailureCategory;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutionRequest;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutionResult;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutor;
import com.agenticsdlc.orchestrator.workflow.execution.ExecutionPlan;
import com.agenticsdlc.orchestrator.workflow.execution.ExecutionPlanService;
import com.agenticsdlc.orchestrator.workflow.persist.TaskExecutionPersistenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.jpa.generate-ddl=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:scheduler-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE"
})
@ActiveProfiles("test")
class ParallelTaskSchedulerIntegrationTests {

    @Autowired private WorkflowService workflowService;
    @Autowired private ExecutionPlanService planService;
    @Autowired private ParallelTaskScheduler scheduler;
    @Autowired private TaskExecutionPersistenceService persistenceService;

    @Autowired private RestartReconciliationService reconciliationService;

    @BeforeEach
    void resetExecutor() {
        ControllableExecutor.reset();
    }

    @Test
    void successfulDiamondWorkflowCompletes() throws Exception {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Diamond", "Run diamond", null)).id();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();
        UUID e = UUID.randomUUID();

        planService.register(diamondPlan(workflowId, a, b, c, d, e));
        ControllableExecutor.configure(5, null);

        assertTrue(scheduler.start(workflowId));
        assertTrue(ControllableExecutor.allExecuted.await(5, TimeUnit.SECONDS));
        scheduler.awaitCompletion(workflowId, 5000);

        ExecutionProgressResponse progress = scheduler.progress(workflowId);
        assertEquals(WorkflowStatus.COMPLETED.name(), progress.workflowStatus());
        assertEquals(5, progress.taskStatuses().values().stream()
                .filter(status -> status.name().equals("SUCCEEDED")).count());
    }

    @Test
    void parallelBranchesOverlapAndDependentJoinWaitsForBoth() throws Exception {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Parallel", "Run parallel", null)).id();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();
        UUID e = UUID.randomUUID();

        planService.register(diamondPlan(workflowId, a, b, c, d, e));
        ControllableExecutor.configure(5, null);
        ControllableExecutor.parallelBarrier = new CountDownLatch(2);
        ControllableExecutor.parallelTaskOne = c;
        ControllableExecutor.parallelTaskTwo = d;

        assertTrue(scheduler.start(workflowId));
        assertTrue(ControllableExecutor.allExecuted.await(5, TimeUnit.SECONDS));
        scheduler.awaitCompletion(workflowId, 5000);

        assertTrue(ControllableExecutor.executionOrder.indexOf(b)
                < ControllableExecutor.executionOrder.indexOf(c));
        assertTrue(ControllableExecutor.executionOrder.indexOf(b)
                < ControllableExecutor.executionOrder.indexOf(d));
        assertTrue(ControllableExecutor.executionOrder.indexOf(c)
                < ControllableExecutor.executionOrder.indexOf(e));
        assertTrue(ControllableExecutor.executionOrder.indexOf(d)
                < ControllableExecutor.executionOrder.indexOf(e));
        assertEquals("COMPLETED", scheduler.progress(workflowId).workflowStatus());
        assertEquals(5, ControllableExecutor.executed.size());
        assertTrue(ControllableExecutor.maximumActiveExecutions.get() <= 4);
    }

    @Test
    void queueBeyondCapacityCompletesAndEachTaskExecutesOnce() throws Exception {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Queue", "Run queue", null)).id();
        List<ExecutionPlan.PlanTask> tasks = new ArrayList<>(110);
        for (int index = 0; index < 110; index++) {
            UUID taskId = UUID.randomUUID();
            tasks.add(planTask(taskId, "T" + index, TaskType.TESTING));
        }
        ExecutionPlan plan = new ExecutionPlan(workflowId, 1, tasks, List.of());
        planService.register(plan);
        ControllableExecutor.configure(110, null);

        assertTrue(scheduler.start(workflowId));
        assertTrue(ControllableExecutor.allExecuted.await(10, TimeUnit.SECONDS));
        scheduler.awaitCompletion(workflowId, 10000);

        assertEquals(110, ControllableExecutor.executed.size());
        assertEquals(110, ControllableExecutor.executionOrder.size());
        assertTrue(ControllableExecutor.maximumActiveExecutions.get() <= 4);
    }

    @Test
    void dependentTaskWaitsForSuccessfulPrerequisites() throws Exception {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Linear", "Run linear", null)).id();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();

        ExecutionPlan plan = new ExecutionPlan(workflowId, 1,
                List.of(planTask(a, "A", TaskType.REQUIREMENT_ANALYSIS),
                        planTask(b, "B", TaskType.TASK_PLANNING),
                        planTask(c, "C", TaskType.TESTING)),
                List.of(new ExecutionPlan.PlanDependency(b, a),
                        new ExecutionPlan.PlanDependency(c, b)));
        planService.register(plan);
        ControllableExecutor.configure(3, null);

        assertTrue(scheduler.start(workflowId));
        assertTrue(ControllableExecutor.allExecuted.await(5, TimeUnit.SECONDS));
        scheduler.awaitCompletion(workflowId, 5000);

        assertTrue(ControllableExecutor.executionOrder.indexOf(a)
                < ControllableExecutor.executionOrder.indexOf(b));
        assertTrue(ControllableExecutor.executionOrder.indexOf(b)
                < ControllableExecutor.executionOrder.indexOf(c));
    }

    @Test
    void failedWorkflowCannotCompleteAndBlocksDownstream() throws Exception {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Failure", "Run failure", null)).id();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();

        ExecutionPlan plan = new ExecutionPlan(workflowId, 1,
                List.of(planTask(a, "A", TaskType.REQUIREMENT_ANALYSIS),
                        planTask(b, "B", TaskType.TASK_PLANNING),
                        planTask(c, "C", TaskType.TESTING)),
                List.of(new ExecutionPlan.PlanDependency(b, a),
                        new ExecutionPlan.PlanDependency(c, b)));
        planService.register(plan);
        ControllableExecutor.configure(2, b);

        assertTrue(scheduler.start(workflowId));
        assertTrue(ControllableExecutor.allExecuted.await(5, TimeUnit.SECONDS));
        scheduler.awaitCompletion(workflowId, 5000);

        assertFalse(ControllableExecutor.executionOrder.contains(c));
        assertFalse(scheduler.progress(workflowId).workflowStatus().equals(WorkflowStatus.COMPLETED.name()));
    }

    @Test
    void staleAndInvalidResultsAreRejected() {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Stale", "Reject stale", null)).id();
        UUID taskId = UUID.randomUUID();
        planService.register(new ExecutionPlan(workflowId, 1,
                List.of(planTask(taskId, "A", TaskType.TESTING)), List.of()));

        Instant now = Instant.now();
        TaskExecutionResult stale = new TaskExecutionResult(workflowId, taskId, 2, 1,
                ExecutionOutcome.SUCCEEDED, Map.of("output", "late"), FailureCategory.NONE,
                null, now, now, List.of());
        assertFalse(persistenceService.recordResult(stale));

        TaskExecutionResult invalidAttempt = new TaskExecutionResult(workflowId, taskId, 1, 99,
                ExecutionOutcome.SUCCEEDED, Map.of("output", "late"), FailureCategory.NONE,
                null, now, now, List.of());
        assertFalse(persistenceService.recordResult(invalidAttempt));
    }

    @Test
    void duplicateAndInvalidStartsLeaveNoStaleActiveRegistration() throws Exception {
        UUID emptyWorkflowId = workflowService.create(new CreateWorkflowRequest("Empty", "No plan", null)).id();
        assertThrows(InvalidRequestException.class, () -> scheduler.start(emptyWorkflowId));

        UUID a = UUID.randomUUID();
        ExecutionPlan plan = new ExecutionPlan(emptyWorkflowId, 1,
                List.of(planTask(a, "A", TaskType.TESTING)), List.of());
        planService.register(plan);
        ControllableExecutor.configure(1, null);

        assertTrue(scheduler.start(emptyWorkflowId));
        assertFalse(scheduler.start(emptyWorkflowId));
        scheduler.awaitCompletion(emptyWorkflowId, 5000);
    }

    @Test
    void competingWorkflowsBothReceiveWorkerCapacity() throws Exception {
        UUID first = workflowService.create(new CreateWorkflowRequest("First", "First workflow", null)).id();
        UUID second = workflowService.create(new CreateWorkflowRequest("Second", "Second workflow", null)).id();
        List<ExecutionPlan.PlanTask> firstTasks = new ArrayList<>();
        for (int i = 0; i < 12; i++) firstTasks.add(planTask(UUID.randomUUID(), "Task " + i, TaskType.TESTING));
        UUID secondTask = UUID.randomUUID();
        planService.register(new ExecutionPlan(first, 1, firstTasks, List.of()));
        planService.register(new ExecutionPlan(second, 1, List.of(planTask(secondTask, "Other", TaskType.TESTING)), List.of()));
        ControllableExecutor.configure(13, null);
        ControllableExecutor.holdTasks = firstTasks.stream().map(ExecutionPlan.PlanTask::taskId).collect(java.util.stream.Collectors.toSet());
        ControllableExecutor.heldEntered = new CountDownLatch(4);
        ControllableExecutor.releaseHeld = new CountDownLatch(1);
        try {
            assertTrue(scheduler.start(first));
            assertTrue(ControllableExecutor.heldEntered.await(5, TimeUnit.SECONDS));
            assertTrue(scheduler.start(second));
        } finally {
            ControllableExecutor.releaseHeld.countDown();
        }
        scheduler.awaitCompletion(first, 10000);
        scheduler.awaitCompletion(second, 10000);
        assertEquals("COMPLETED", scheduler.progress(first).workflowStatus());
        assertEquals("COMPLETED", scheduler.progress(second).workflowStatus());
        assertEquals(13, ControllableExecutor.executionOrder.size());
        assertTrue(ControllableExecutor.maximumActiveExecutions.get() <= 4);
        assertEquals(0, scheduler.activeExecutionCount());
    }

    @Test
    void cancellationRejectsLateResultAndDrainsWorker() throws Exception {
        UUID workflow = workflowService.create(new CreateWorkflowRequest("Cancel", "Cancel execution", null)).id();
        UUID task = UUID.randomUUID(), dependent = UUID.randomUUID();
        planService.register(new ExecutionPlan(workflow, 1, List.of(planTask(task, "Root", TaskType.TESTING),
                planTask(dependent, "Child", TaskType.DOCUMENTATION)), List.of(new ExecutionPlan.PlanDependency(dependent, task))));
        ControllableExecutor.configure(1, null);
        ControllableExecutor.holdTasks = Set.of(task);
        ControllableExecutor.heldEntered = new CountDownLatch(1);
        ControllableExecutor.releaseHeld = new CountDownLatch(1);
        try {
            assertTrue(scheduler.start(workflow));
            assertTrue(ControllableExecutor.heldEntered.await(5, TimeUnit.SECONDS));
            scheduler.cancel(workflow);
            assertEquals("SAFE_STOPPED", scheduler.progress(workflow).workflowStatus());
            assertEquals(TaskStatus.INVALIDATED, scheduler.progress(workflow).taskStatuses().get(task));
            assertThrows(java.util.concurrent.TimeoutException.class, () -> scheduler.awaitCompletion(workflow, 10));
            Instant now = Instant.now();
            assertFalse(persistenceService.recordResult(new TaskExecutionResult(workflow, task, 1, 1,
                    ExecutionOutcome.SUCCEEDED, Map.of("output", "late"), FailureCategory.NONE, null, now, now, List.of("synthetic://late"))));
        } finally {
            ControllableExecutor.releaseHeld.countDown();
        }
        scheduler.awaitCompletion(workflow, 5000);
        assertEquals(TaskStatus.BLOCKED, scheduler.progress(workflow).taskStatuses().get(dependent));
        assertFalse(ControllableExecutor.executed.contains(dependent));
        assertEquals(0, scheduler.activeExecutionCount());
    }

    @Test
    void restartReconciliationPersistsSafeStopWithoutReplay() {
        UUID workflow = workflowService.create(new CreateWorkflowRequest("Interrupted", "Restart test", null)).id();
        UUID task = UUID.randomUUID(), dependent = UUID.randomUUID();
        planService.register(new ExecutionPlan(workflow, 1, List.of(planTask(task, "Root", TaskType.TESTING),
                planTask(dependent, "Child", TaskType.DOCUMENTATION)), List.of(new ExecutionPlan.PlanDependency(dependent, task))));
        persistenceService.startWorkflow(workflow);
        assertTrue(persistenceService.claim(workflow, task, 1));
        assertFalse(persistenceService.claim(workflow, dependent, 1));
        reconciliationService.reconcileInterruptedTasks();
        var progress = scheduler.progress(workflow);
        assertEquals("SAFE_STOPPED", progress.workflowStatus());
        assertEquals(TaskStatus.INVALIDATED, progress.taskStatuses().get(task));
        assertEquals(TaskStatus.BLOCKED, progress.taskStatuses().get(dependent));
        assertFalse(scheduler.start(workflow));
    }

    @Test
    void mediumRiskAndApprovalRequiredTasksFailClosed() throws Exception {
        for (boolean approval : List.of(false, true)) {
            UUID workflow = workflowService.create(new CreateWorkflowRequest("Policy", "Policy test", null)).id();
            UUID task = UUID.randomUUID();
            planService.register(new ExecutionPlan(workflow, 1, List.of(new ExecutionPlan.PlanTask(task, "Restricted",
                    "Restricted task", TaskType.TESTING, approval ? RiskLevel.LOW : RiskLevel.MEDIUM, approval, 0)), List.of()));
            assertTrue(scheduler.start(workflow));
            scheduler.awaitCompletion(workflow, 5000);
            assertEquals("SAFE_STOPPED", scheduler.progress(workflow).workflowStatus());
            assertEquals(TaskStatus.BLOCKED, scheduler.progress(workflow).taskStatuses().get(task));
            assertFalse(ControllableExecutor.executed.contains(task));
        }
        assertEquals(0, scheduler.activeExecutionCount());
    }

    private static ExecutionPlan diamondPlan(UUID workflowId, UUID a, UUID b, UUID c, UUID d, UUID e) {
        return new ExecutionPlan(workflowId, 1,
                List.of(planTask(a, "A", TaskType.REQUIREMENT_ANALYSIS),
                        planTask(b, "B", TaskType.TASK_PLANNING),
                        planTask(c, "C", TaskType.TESTING),
                        planTask(d, "D", TaskType.DOCUMENTATION),
                        planTask(e, "E", TaskType.RELEASE_READINESS)),
                List.of(new ExecutionPlan.PlanDependency(b, a),
                        new ExecutionPlan.PlanDependency(c, b),
                        new ExecutionPlan.PlanDependency(d, b),
                        new ExecutionPlan.PlanDependency(e, c),
                        new ExecutionPlan.PlanDependency(e, d)));
    }

    private static ExecutionPlan.PlanTask planTask(UUID id, String name, TaskType taskType) {
        return new ExecutionPlan.PlanTask(id, name, name + " task", taskType,
                RiskLevel.LOW, false, 0);
    }

    @TestConfiguration
    static class ExecutorConfiguration {
        @Bean
        @Primary
        TaskExecutor taskExecutor() {
            return new ControllableExecutor();
        }
    }

    static class ControllableExecutor implements TaskExecutor {
        private static volatile CountDownLatch allExecuted;
        private static volatile UUID failedTaskId;
        static final List<UUID> executionOrder = Collections.synchronizedList(new ArrayList<>());
        static final Set<UUID> executed = ConcurrentHashMap.newKeySet();
        static volatile CountDownLatch parallelBarrier;
        static volatile UUID parallelTaskOne;
        static volatile UUID parallelTaskTwo;
        static volatile Set<UUID> holdTasks = Set.of();
        static volatile CountDownLatch heldEntered;
        static volatile CountDownLatch releaseHeld;
        static final AtomicInteger activeExecutions = new AtomicInteger();
        static final AtomicInteger maximumActiveExecutions = new AtomicInteger();

        static void reset() {
            executionOrder.clear();
            executed.clear();
            allExecuted = new CountDownLatch(1);
            failedTaskId = null;
            parallelBarrier = null;
            parallelTaskOne = null;
            parallelTaskTwo = null;
            holdTasks = Set.of();
            heldEntered = null;
            releaseHeld = null;
            activeExecutions.set(0);
            maximumActiveExecutions.set(0);
        }

        static void configure(int executions, UUID failureTaskId) {
            allExecuted = new CountDownLatch(executions);
            failedTaskId = failureTaskId;
        }

        @Override
        public TaskExecutionResult execute(TaskExecutionRequest request) {
            int active = activeExecutions.incrementAndGet();
            maximumActiveExecutions.accumulateAndGet(active, Math::max);
            try {
                executionOrder.add(request.taskId());
                if (holdTasks.contains(request.taskId())) {
                    heldEntered.countDown();
                    try {
                        if (!releaseHeld.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Test hold timed out");
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("Test interrupted", e);
                    }
                }
                if (parallelBarrier != null
                        && (request.taskId().equals(parallelTaskOne) || request.taskId().equals(parallelTaskTwo))) {
                    parallelBarrier.countDown();
                    try {
                        if (!parallelBarrier.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Parallel branches did not overlap");
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    }
                }
                executed.add(request.taskId());
                Instant now = Instant.now();
                ExecutionOutcome outcome = request.taskId().equals(failedTaskId)
                        ? ExecutionOutcome.FAILED : ExecutionOutcome.SUCCEEDED;
                allExecuted.countDown();
                return new TaskExecutionResult(request.workflowId(), request.taskId(), request.planVersion(),
                        request.attemptNumber(), outcome,
                        outcome == ExecutionOutcome.SUCCEEDED ? Map.of("syntheticOutput", "ok") : Map.of(),
                        outcome == ExecutionOutcome.SUCCEEDED ? FailureCategory.NONE : FailureCategory.EXECUTION,
                        outcome == ExecutionOutcome.SUCCEEDED ? null : "controlled synthetic failure",
                        now, Instant.now(), List.of("synthetic://" + request.taskId()));
            } finally {
                activeExecutions.decrementAndGet();
            }
        }
    }
}
