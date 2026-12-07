package com.agenticsdlc.orchestrator.analysis;

import com.agenticsdlc.orchestrator.ai.*;
import com.agenticsdlc.orchestrator.dto.CreateWorkflowRequest;
import com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException;
import com.agenticsdlc.orchestrator.model.ScenarioType;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.service.WorkflowService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {"agentic.ai.enabled=true", "agentic.ai.smoke-test=false",
        "spring.datasource.url=jdbc:h2:mem:requirement-analysis-test;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"})
@ActiveProfiles("test")
@Import(RequirementAnalysisIntegrationTests.FixtureConfiguration.class)
class RequirementAnalysisIntegrationTests {
    @Autowired private WorkflowService workflows;
    @Autowired private RequirementAnalysisService service;
    @Autowired private RequirementAnalysisState state;

    @TestConfiguration(proxyBeanMethods = false)
    static class FixtureConfiguration {
        @Bean @Primary AiProvider fixtureProvider() {
            return request -> {
                assertFalse(TransactionSynchronizationManager.isActualTransactionActive(), "AI must run outside a transaction");
                String text = AnalysisJsonTests.VALID;
                if (request.prompt().contains("INVALID_FIXTURE")) text = "not JSON";
                if (request.prompt().contains("ALWAYS_AMBIGUOUS") ||
                        (request.prompt().contains("AMBIGUOUS_FIXTURE") && !request.prompt().contains("100 requests per second")))
                    text = text.replace("\"clarificationQuestions\":[]", "\"clarificationQuestions\":[\"Expected traffic?\"]");
                return new AiResponse(request.correlationId(), "test-fixture", text, Duration.ofMillis(10), 0);
            };
        }
    }
    private UUID create(String text) {
        return workflows.create(new CreateWorkflowRequest("Analysis test", text, ScenarioType.AMBIGUOUS)).id();
    }
    @Test void clearRequirementPersistsNormalizedResult() {
        UUID id = create("Build URL shortener");
        var response = service.analyze(id, null);
        assertEquals(WorkflowStatus.PLANNING, response.workflowStatus());
        assertEquals("Build short URLs", workflows.get(id).normalizedRequirement());
        assertEquals("Build URL shortener", workflows.get(id).originalRequirement());
        assertEquals(1, state.get(id).rounds().size());
        assertThrows(InvalidStateTransitionException.class, () -> service.analyze(id, null));
    }
    @Test void clarificationIsVersionedAndHistoryPreserved() {
        UUID id = create("AMBIGUOUS_FIXTURE");
        var first = service.analyze(id, null);
        assertEquals(WorkflowStatus.AWAITING_CLARIFICATION, first.workflowStatus());
        assertThrows(InvalidStateTransitionException.class,
                () -> service.analyze(id, new ClarificationRequest(2, List.of("wrong version"))));
        var second = service.analyze(id, new ClarificationRequest(1, List.of("100 requests per second")));
        assertEquals(WorkflowStatus.PLANNING, second.workflowStatus());
        assertEquals(2, second.requirementVersion());
        assertEquals(2, second.rounds().size());
        assertEquals("100 requests per second", second.rounds().get(1).answers().get(0).answer());
        assertEquals(1, second.rounds().get(0).analysis().clarificationQuestions().size());
    }
    @Test void malformedAiOutputFailsWithoutAdvancingToPlanning() {
        UUID id = create("INVALID_FIXTURE");
        assertThrows(AiExecutionException.class, () -> service.analyze(id, null));
        var response = state.get(id);
        assertEquals(WorkflowStatus.FAILED, response.workflowStatus());
        assertEquals("INVALID_RESPONSE", response.rounds().get(0).failureCategory());
        assertNull(response.rounds().get(0).analysis());
    }
    @Test void unresolvedAmbiguityHasBoundedRounds() {
        UUID id = create("ALWAYS_AMBIGUOUS");
        service.analyze(id, null);
        service.analyze(id, new ClarificationRequest(1, List.of("unknown")));
        var last = service.analyze(id, new ClarificationRequest(2, List.of("still unknown")));
        assertEquals(WorkflowStatus.SAFE_STOPPED, last.workflowStatus());
        assertEquals(3, last.rounds().size());
    }
    @Test void duplicateClaimAndInterruptedAnalysisAreReconciled() {
        UUID id = create("Build URL shortener");
        var claim = state.claim(id, null);
        assertThrows(InvalidStateTransitionException.class, () -> state.claim(id, null));
        state.reconcile(id);
        var response = state.get(id);
        assertEquals(WorkflowStatus.SAFE_STOPPED, response.workflowStatus());
        assertEquals(RequirementAnalysisAttempt.Status.INTERRUPTED, response.rounds().get(0).status());
        var ai = new AiResponse(claim.request().correlationId(), "test", AnalysisJsonTests.VALID, Duration.ZERO, 0);
        assertThrows(InvalidStateTransitionException.class,
                () -> state.complete(claim, ai, new AnalysisJson().parse(ai.text(), ai.correlationId())));
    }
}
