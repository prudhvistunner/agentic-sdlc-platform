package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.ai.*;
import com.agenticsdlc.orchestrator.analysis.RequirementAnalysisService;
import com.agenticsdlc.orchestrator.dto.CreateWorkflowRequest;
import com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException;
import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.repository.*;
import com.agenticsdlc.orchestrator.service.WorkflowService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.Duration;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"agentic.ai.enabled=true","agentic.ai.smoke-test=false",
    "spring.datasource.url=jdbc:h2:mem:planning-test;DB_CLOSE_DELAY=-1","spring.jpa.hibernate.ddl-auto=create-drop"})
@ActiveProfiles("test")
@Import(PlanningIntegrationTests.Fixture.class)
class PlanningIntegrationTests {
    @Autowired WorkflowService workflows;
    @Autowired RequirementAnalysisService analysis;
    @Autowired PlanningService planning;
    @Autowired PlanningState state;
    @Autowired ArchitectureDecisionRepository decisions;
    @Autowired WorkflowContextRepository contexts;
    @Autowired WorkflowTaskRepository tasks;

    @TestConfiguration(proxyBeanMethods=false)
    static class Fixture {
        @Bean @Primary AiProvider fixturePlanningProvider() {
            return request -> {
                assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
                String response = """
                    {"normalizedRequirement":"Build links","functionalRequirements":["Create links"],
                    "nonFunctionalRequirements":[],"constraints":[],"assumptions":[],
                    "acceptanceCriteria":["Create links"],"risks":[],"clarificationQuestions":[]}
                    """;
                if (request.prompt().contains("Produce a concrete architecture")) response = PlanJsonTests.VALID;
                return new AiResponse(request.correlationId(), "test-fixture", response, Duration.ofMillis(10), 0);
            };
        }
    }
    private UUID create(ScenarioType scenario) {
        return workflows.create(new CreateWorkflowRequest("Planning test", "Build links", scenario)).id();
    }
    @Test void createsProposalWithoutExecutingOrRegisteringTasks() {
        UUID id = create(ScenarioType.GREENFIELD);
        var requirement = analysis.analyze(id, null);
        var response = planning.generate(id);
        assertEquals(WorkflowStatus.AWAITING_APPROVAL, response.workflowStatus());
        assertEquals(requirement.rounds().get(0).correlationId(), response.attempts().get(0).sourceAnalysisId());
        assertEquals(5, response.attempts().get(0).proposal().tasks().size());
        assertEquals(1, decisions.findByWorkflowRunIdAndPlanVersion(id, 1).size());
        assertEquals(1, contexts.findByWorkflowRunIdAndPlanVersion(id, 1).size());
        assertEquals(0, tasks.countByWorkflowRunIdAndPlanVersion(id, 1));
        assertEquals(response, state.get(id));
        assertThrows(InvalidStateTransitionException.class, () -> planning.generate(id));
    }
    @Test void rejectsUnanalyzedAndBrownfieldWithoutSource() {
        UUID id = create(ScenarioType.GREENFIELD);
        assertThrows(InvalidStateTransitionException.class, () -> planning.generate(id));
        UUID brown = create(ScenarioType.BROWNFIELD);
        analysis.analyze(brown, null);
        assertThrows(InvalidStateTransitionException.class, () -> planning.generate(brown));
        assertTrue(state.get(brown).attempts().isEmpty());
    }
    @Test void interruptedPlanningIsReconciledWithoutReplay() {
        UUID id = create(ScenarioType.GREENFIELD);
        analysis.analyze(id, null);
        var claim = state.claim(id);
        state.reconcile(claim.request().correlationId(), id);
        var response = state.get(id);
        assertEquals(WorkflowStatus.SAFE_STOPPED, response.workflowStatus());
        assertEquals(PlanningAttempt.Status.INTERRUPTED, response.attempts().get(0).status());
        assertNull(response.attempts().get(0).proposal());
    }
}
