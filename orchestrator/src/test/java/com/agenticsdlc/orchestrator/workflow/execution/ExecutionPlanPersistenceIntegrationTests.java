package com.agenticsdlc.orchestrator.workflow.execution;

import com.agenticsdlc.orchestrator.dto.CreateWorkflowRequest;
import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.TaskType;
import com.agenticsdlc.orchestrator.repository.TaskDependencyRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import com.agenticsdlc.orchestrator.service.WorkflowService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(properties = {
        "spring.jpa.generate-ddl=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:plan-persistence-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE"
})
@ActiveProfiles("test")
class ExecutionPlanPersistenceIntegrationTests {

    @Autowired private WorkflowService workflowService;
    @Autowired private ExecutionPlanService planService;
    @Autowired private WorkflowTaskRepository taskRepository;
    @Autowired private TaskDependencyRepository dependencyRepository;

    @Test
    void registersUuidTasksAndDependencies() {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Plan", "Register plan", null)).id();
        UUID taskA = UUID.randomUUID();
        UUID taskB = UUID.randomUUID();

        planService.register(new ExecutionPlan(workflowId, 1,
                List.of(task(taskA, "A"), task(taskB, "B")),
                List.of(new ExecutionPlan.PlanDependency(taskB, taskA))));

        assertEquals(2, taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, 1).size());
        assertEquals(1, dependencyRepository.findByWorkflowRunIdAndPlanVersion(workflowId, 1).size());
    }

    @Test
    void rejectsDuplicateTaskIdentifiers() {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Duplicate", "Reject duplicate", null)).id();
        UUID duplicate = UUID.randomUUID();

        assertThrows(InvalidRequestException.class, () -> planService.register(new ExecutionPlan(workflowId, 1,
                List.of(task(duplicate, "A"), task(duplicate, "B")), List.of())));
        assertEquals(0, taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, 1).size());
    }

    @Test
    void rejectsConflictingTaskIdentity() {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Conflict", "Reject conflict", null)).id();
        UUID taskId = UUID.randomUUID();

        planService.register(new ExecutionPlan(workflowId, 1,
                List.of(task(taskId, "A")), List.of()));

        assertThrows(InvalidRequestException.class,
                () -> planService.register(new ExecutionPlan(workflowId, 1,
                        List.of(new ExecutionPlan.PlanTask(taskId, "Renamed", "conflicting identity",
                                TaskType.TESTING, RiskLevel.LOW, false, 0)), List.of())));
    }

    @Test
    void concurrentPlanRegistrationAndStartAreSerialized() throws Exception {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Concurrent", "Serialize", null)).id();
        UUID taskId = UUID.randomUUID();
        CountDownLatch ready = new CountDownLatch(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> registration = executor.submit(() -> {
                ready.countDown();
                planService.register(new ExecutionPlan(workflowId, 1,
                        List.of(task(taskId, "A")), List.of()));
            });
            Future<?> conflictingRegistration = executor.submit(() -> {
                ready.countDown();
                planService.register(new ExecutionPlan(workflowId, 1,
                        List.of(task(taskId, "Conflicting")), List.of()));
            });
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            boolean oneSucceeded = false;
            try {
                registration.get(5, TimeUnit.SECONDS);
                oneSucceeded = true;
            } catch (java.util.concurrent.ExecutionException exception) {
                assertTrue(exception.getCause() instanceof InvalidRequestException);
            }
            try {
                conflictingRegistration.get(5, TimeUnit.SECONDS);
                oneSucceeded = true;
            } catch (java.util.concurrent.ExecutionException exception) {
                assertTrue(exception.getCause() instanceof InvalidRequestException);
            }
            assertTrue(oneSucceeded);
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void rejectsConflictingSameVersionDependencies() {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("DependencyConflict", "Reject conflict", null)).id();
        UUID taskA = UUID.randomUUID();
        UUID taskB = UUID.randomUUID();

        planService.register(new ExecutionPlan(workflowId, 1,
                List.of(task(taskA, "A"), task(taskB, "B")),
                List.of(new ExecutionPlan.PlanDependency(taskB, taskA))));

        assertThrows(InvalidRequestException.class, () -> planService.register(new ExecutionPlan(workflowId, 1,
                List.of(task(taskA, "A"), task(taskB, "B")),
                List.of(new ExecutionPlan.PlanDependency(taskA, taskB)))));
    }

    @Test
    void rollsBackTasksWhenDependencyRegistrationFails() {
        UUID workflowId = workflowService.create(new CreateWorkflowRequest("Rollback", "Reject bad dependency", null)).id();
        UUID taskA = UUID.randomUUID();
        UUID taskB = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class, () -> planService.register(new ExecutionPlan(workflowId, 1,
                List.of(task(taskA, "A"), task(taskB, "B")),
                List.of(new ExecutionPlan.PlanDependency(taskA, UUID.randomUUID())))));
        assertEquals(0, taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, 1).size());
        assertEquals(0, dependencyRepository.findByWorkflowRunIdAndPlanVersion(workflowId, 1).size());
    }

    private static ExecutionPlan.PlanTask task(UUID id, String name) {
        return new ExecutionPlan.PlanTask(id, name, name + " task",
                TaskType.TESTING, RiskLevel.LOW, false, 0);
    }
}
