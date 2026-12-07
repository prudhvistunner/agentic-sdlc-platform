package com.agenticsdlc.orchestrator;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.model.ArchitectureDecision;
import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.ScenarioType;
import com.agenticsdlc.orchestrator.model.TaskDependency;
import com.agenticsdlc.orchestrator.model.TaskType;
import com.agenticsdlc.orchestrator.model.WorkflowContext;
import com.agenticsdlc.orchestrator.model.WorkflowRun;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import com.agenticsdlc.orchestrator.repository.ArchitectureDecisionRepository;
import com.agenticsdlc.orchestrator.repository.TaskDependencyRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowContextRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import com.agenticsdlc.orchestrator.workflow.TaskDependencyValidator;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "spring.jpa.generate-ddl=true",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:orchestrator-persistence-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE"
})
@ActiveProfiles("test")
@Transactional
class WorkflowPersistenceIntegrationTests {

    @Autowired private WorkflowRunRepository workflowRepository;
    @Autowired private WorkflowTaskRepository taskRepository;
    @Autowired private TaskDependencyRepository dependencyRepository;
    @Autowired private WorkflowContextRepository contextRepository;
    @Autowired private ArchitectureDecisionRepository decisionRepository;
    @Autowired private TaskDependencyValidator dependencyValidator;
    @Autowired private EntityManager entityManager;

    @Test
    void createAndPersistWorkflowWithVersions() {
        WorkflowRun workflow = new WorkflowRun("Build platform", "  Build a platform\n", "Build a platform",
                ScenarioType.GREENFIELD);

        WorkflowRun saved = workflowRepository.saveAndFlush(workflow);

        assertNotNull(saved.getId());
        assertEquals(1, saved.getRequirementVersion());
        assertEquals(1, saved.getPlanVersion());
        assertEquals("  Build a platform\n", saved.getOriginalRequirement());
        assertTrue(workflowRepository.findById(saved.getId()).isPresent());
    }

    @Test
    void persistDependencyAndRejectDuplicate() {
        WorkflowRun workflow = workflowRepository.saveAndFlush(new WorkflowRun("Tasks", "Plan tasks", "Plan tasks", ScenarioType.BROWNFIELD));
        WorkflowTask first = taskRepository.saveAndFlush(new WorkflowTask(workflow.getId(), "Analyze", null,
                TaskType.REQUIREMENT_ANALYSIS, RiskLevel.LOW, false, 0, 1));
        WorkflowTask second = taskRepository.saveAndFlush(new WorkflowTask(workflow.getId(), "Implement", null,
                TaskType.IMPLEMENTATION, RiskLevel.HIGH, true, 2, 1));

        TaskDependency dependency = new TaskDependency(workflow.getId(), second.getId(), first.getId(), 1);
        dependencyRepository.saveAndFlush(dependency);

        assertEquals(1, dependencyRepository.findByWorkflowRunIdAndTaskId(workflow.getId(), second.getId()).size());
        assertThrows(DataIntegrityViolationException.class,
                () -> dependencyRepository.saveAndFlush(new TaskDependency(workflow.getId(), second.getId(), first.getId(), 1)));
    }

    @Test
    void rejectSelfDependencyAndCrossWorkflowDependency() {
        WorkflowRun firstWorkflow = workflowRepository.saveAndFlush(new WorkflowRun("One", "One", "One", ScenarioType.GREENFIELD));
        WorkflowRun secondWorkflow = workflowRepository.saveAndFlush(new WorkflowRun("Two", "Two", "Two", ScenarioType.BROWNFIELD));
        WorkflowTask firstTask = taskRepository.saveAndFlush(new WorkflowTask(firstWorkflow.getId(), "First", null,
                TaskType.CODEBASE_ANALYSIS, RiskLevel.MEDIUM, false, 0, 1));
        WorkflowTask secondTask = taskRepository.saveAndFlush(new WorkflowTask(secondWorkflow.getId(), "Second", null,
                TaskType.TESTING, RiskLevel.MEDIUM, false, 0, 1));

        assertThrows(IllegalArgumentException.class,
                () -> new TaskDependency(firstWorkflow.getId(), firstTask.getId(), firstTask.getId(), 1));
        assertThrows(InvalidRequestException.class,
                () -> dependencyValidator.validate(firstWorkflow.getId(), firstTask.getId(), secondTask.getId()));
    }

    @Test
    void persistVersionedContextAndArchitectureDecision() {
        WorkflowRun workflow = workflowRepository.saveAndFlush(new WorkflowRun("Context", "Context", "Context", ScenarioType.AMBIGUOUS));
        WorkflowTask task = taskRepository.saveAndFlush(new WorkflowTask(workflow.getId(), "Design", null,
                TaskType.ARCHITECTURE_DESIGN, RiskLevel.HIGH, true, 0, 1));

        contextRepository.saveAndFlush(new WorkflowContext(workflow.getId(), task.getId(),
                "repository-layout", "Maven multi-module", 2, 1));
        decisionRepository.saveAndFlush(new ArchitectureDecision(workflow.getId(), task.getId(),
                "Use Spring Boot", "Create a modular Spring Boot orchestrator", "Existing platform stack",
                "Standalone service", "PROPOSED", null, 1));

        assertEquals(1, contextRepository.findByWorkflowRunIdAndContextKeyAndContextVersion(
                workflow.getId(), "repository-layout", 2).size());
        assertEquals(1, decisionRepository.findByWorkflowRunIdAndPlanVersion(workflow.getId(), 1).size());
    }

    @Test
    void rejectDuplicateAndIncompatiblePlanDependencies() {
        WorkflowRun workflow = workflowRepository.saveAndFlush(new WorkflowRun("Dependencies", "Dependencies", "Dependencies", ScenarioType.GREENFIELD));
        WorkflowTask first = taskRepository.saveAndFlush(new WorkflowTask(workflow.getId(), "First", null,
                TaskType.REQUIREMENT_ANALYSIS, RiskLevel.LOW, false, 0, 1));
        WorkflowTask second = taskRepository.saveAndFlush(new WorkflowTask(workflow.getId(), "Second", null,
                TaskType.IMPLEMENTATION, RiskLevel.MEDIUM, false, 0, 1));

        dependencyValidator.validate(workflow.getId(), second.getId(), first.getId(), 1);
        dependencyRepository.saveAndFlush(new TaskDependency(workflow.getId(), second.getId(), first.getId(), 1));

        assertThrows(com.agenticsdlc.orchestrator.exception.InvalidRequestException.class,
                () -> dependencyValidator.validate(workflow.getId(), second.getId(), first.getId(), 1));
        assertThrows(com.agenticsdlc.orchestrator.exception.InvalidRequestException.class,
                () -> dependencyValidator.validate(workflow.getId(), second.getId(), first.getId(), 2));
    }

    @Test
    void rejectCrossWorkflowContextSourceAndSupersededDecision() {
        WorkflowRun first = workflowRepository.saveAndFlush(new WorkflowRun("First", "First", "First", ScenarioType.GREENFIELD));
        WorkflowRun second = workflowRepository.saveAndFlush(new WorkflowRun("Second", "Second", "Second", ScenarioType.BROWNFIELD));
        WorkflowTask firstTask = taskRepository.saveAndFlush(new WorkflowTask(first.getId(), "First task", null,
                TaskType.ARCHITECTURE_DESIGN, RiskLevel.HIGH, false, 0, 1));
        WorkflowTask secondTask = taskRepository.saveAndFlush(new WorkflowTask(second.getId(), "Second task", null,
                TaskType.TESTING, RiskLevel.MEDIUM, false, 0, 1));

        com.agenticsdlc.orchestrator.workflow.WorkflowDomainIntegrityValidator integrityValidator =
                new com.agenticsdlc.orchestrator.workflow.WorkflowDomainIntegrityValidator(taskRepository, decisionRepository);

        assertThrows(InvalidRequestException.class,
                () -> integrityValidator.validateSourceTask(first.getId(), secondTask.getId(), 1));
        assertThrows(IllegalArgumentException.class,
                () -> new WorkflowContext(first.getId(), firstTask.getId(), "", "value", 1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new ArchitectureDecision(first.getId(), firstTask.getId(), "Title", "Description", "Rationale",
                        null, "PROPOSED", null, 0));

        ArchitectureDecision existing = decisionRepository.saveAndFlush(new ArchitectureDecision(first.getId(), firstTask.getId(),
                "Existing", "Existing description", "Existing rationale", null, "PROPOSED", null, 1));
        assertThrows(InvalidRequestException.class,
                () -> integrityValidator.validateSupersedes(second.getId(), existing.getId()));
    }

    @Test
    void databaseCheckConstraintsRejectInvalidVersionAndRetryValues() {
        WorkflowRun workflow = workflowRepository.saveAndFlush(new WorkflowRun("Constraints", "Constraints", "Constraints", ScenarioType.GREENFIELD));

        assertThrows(RuntimeException.class, () -> {
            entityManager.createNativeQuery(
                    "UPDATE workflow_runs SET requirement_version = 0 WHERE id = :id")
                    .setParameter("id", workflow.getId())
                    .executeUpdate();
            entityManager.flush();
        });

        WorkflowTask task = new WorkflowTask(workflow.getId(), "Constraint task", null,
                TaskType.TESTING, RiskLevel.LOW, false, 10, 1);
        taskRepository.saveAndFlush(task);

        assertThrows(RuntimeException.class, () -> {
            entityManager.createNativeQuery(
                    "UPDATE workflow_tasks SET attempt_count = 12, max_retries = 10 WHERE id = :id")
                    .setParameter("id", task.getId())
                    .executeUpdate();
            entityManager.flush();
        });
    }

    @Test
    void supersededDecisionReferencesExistingSameWorkflowDecisionAndPreservesHistory() {
        WorkflowRun workflow = workflowRepository.saveAndFlush(new WorkflowRun("Decisions", "Decisions", "Decisions", ScenarioType.GREENFIELD));
        ArchitectureDecision original = decisionRepository.saveAndFlush(new ArchitectureDecision(workflow.getId(), null,
                "Original decision", "Original description", "Original rationale", null, "PROPOSED", null, 1));

        com.agenticsdlc.orchestrator.workflow.WorkflowDomainIntegrityValidator validator =
                new com.agenticsdlc.orchestrator.workflow.WorkflowDomainIntegrityValidator(taskRepository, decisionRepository);
        validator.validateSupersedes(workflow.getId(), original.getId());

        ArchitectureDecision replacement = decisionRepository.saveAndFlush(new ArchitectureDecision(workflow.getId(), null,
                "Replacement decision", "Replacement description", "Replacement rationale", null,
                "PROPOSED", original.getId(), 2));

        assertEquals(original.getId(), replacement.getSupersedesDecisionId());
        assertTrue(decisionRepository.findById(original.getId()).isPresent());
        assertEquals("Original decision", decisionRepository.findById(original.getId()).get().getDecisionTitle());
    }

    @Test
    void optimisticLockRejectsStaleUpdate() {
        WorkflowRun saved = workflowRepository.saveAndFlush(new WorkflowRun("Lock", "Lock", "Lock", ScenarioType.GREENFIELD));
        UUID id = saved.getId();
        entityManager.clear();

        WorkflowRun stale = entityManager.find(WorkflowRun.class, id);
        entityManager.detach(stale);
        entityManager.clear();

        WorkflowRun latest = entityManager.find(WorkflowRun.class, id);
        latest.setName("Latest update");
        entityManager.merge(latest);
        entityManager.flush();
        entityManager.clear();

        stale.setName("Stale update");
        assertThrows(OptimisticLockException.class, () -> {
            entityManager.merge(stale);
            entityManager.flush();
        });
    }
}
