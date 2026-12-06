package com.agenticsdlc.orchestrator.workflow.scheduler;

import com.agenticsdlc.orchestrator.dto.CreateWorkflowRequest;
import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.TaskType;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.service.WorkflowService;
import com.agenticsdlc.orchestrator.workflow.contracts.ExecutionOutcome;
import com.agenticsdlc.orchestrator.workflow.contracts.FailureCategory;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutionRequest;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutionResult;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutor;
import com.agenticsdlc.orchestrator.workflow.execution.ExecutionPlan;
import com.agenticsdlc.orchestrator.workflow.execution.ExecutionPlanService;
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
        awaitWorkflowStatus(workflowId, WorkflowStatus.COMPLETED);

        ExecutionProgressResponse progress = scheduler.progress(workflowId);
        assertEquals(WorkflowStatus.COMPLETED.name(), progress.workflowStatus());
        assertEquals(5, progress.taskStatuses().values().stream()
                .filter(status -> status.name().equals("SUCCEEDED")).count());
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
        awaitWorkflowStatus(workflowId, WorkflowStatus.COMPLETED);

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
        awaitWorkflowStatus(workflowId, WorkflowStatus.FAILED);

        assertFalse(ControllableExecutor.executionOrder.contains(c));
        assertFalse(scheduler.progress(workflowId).workflowStatus().equals(WorkflowStatus.COMPLETED.name()));
    }

    @Test
    void duplicateAndInvalidStartsLeaveNoStaleActiveRegistration() {
        UUID emptyWorkflowId = workflowService.create(new CreateWorkflowRequest("Empty", "No plan", null)).id();
        assertThrows(InvalidRequestException.class, () -> scheduler.start(emptyWorkflowId));

        UUID a = UUID.randomUUID();
        ExecutionPlan plan = new ExecutionPlan(emptyWorkflowId, 1,
                List.of(planTask(a, "A", TaskType.TESTING)), List.of());
        planService.register(plan);
        ControllableExecutor.configure(1, null);

        assertTrue(scheduler.start(emptyWorkflowId));
        assertFalse(scheduler.start(emptyWorkflowId));
    }

    private void awaitWorkflowStatus(UUID workflowId, WorkflowStatus expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (scheduler.progress(workflowId).workflowStatus().equals(expected.name())) return;
            Thread.onSpinWait();
        }
        assertEquals(expected.name(), scheduler.progress(workflowId).workflowStatus());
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

        static void reset() {
            executionOrder.clear();
            executed.clear();
            allExecuted = new CountDownLatch(1);
            failedTaskId = null;
        }

        static void configure(int executions, UUID failureTaskId) {
            allExecuted = new CountDownLatch(executions);
            failedTaskId = failureTaskId;
        }

        @Override
        public TaskExecutionResult execute(TaskExecutionRequest request) {
            executionOrder.add(request.taskId());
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
        }
    }
}
