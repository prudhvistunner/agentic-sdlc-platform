package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.ai.*;
import com.agenticsdlc.orchestrator.governance.*;
import com.agenticsdlc.orchestrator.generation.*;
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
    "agentic.brownfield.root=","agentic.brownfield.files=",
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
    @Autowired PlanApprovalService approvals;
    @Autowired GenerationService generation;
    @Autowired GenerationState generationState;
    @Autowired org.springframework.transaction.support.TransactionTemplate transaction;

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
                if (request.prompt().contains("Generate an independent runnable")) response = """
                    {"files":[{"path":"pom.xml","content":"<project/>"},
                    {"path":"README.md","content":"Fixture only"},
                    {"path":"src/main/java/demo/App.java","content":"package demo; class App {}"},
                    {"path":"src/test/java/demo/AppTest.java","content":"package demo; class AppTest {}"}],"limitations":["Not built"]}
                    """;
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
    @Test void invalidPlanningRetryPreservesAnalysisAndFailedAttempt() {
        UUID id = create(ScenarioType.GREENFIELD);
        analysis.analyze(id, null);
        var claim = state.claim(id);
        state.fail(claim, "INVALID_RESPONSE");
        var retry = new PlanningState.RetryRequest(claim.request().correlationId(), 1, 1);
        var reopened = state.retry(id, retry);
        assertEquals(WorkflowStatus.PLANNING, reopened.workflowStatus());
        assertEquals(2, reopened.planVersion());
        assertEquals(PlanningAttempt.Status.FAILED, reopened.attempts().get(0).status());
        assertThrows(InvalidStateTransitionException.class, () -> state.retry(id, retry));
        var result = planning.generate(id);
        assertEquals(WorkflowStatus.AWAITING_APPROVAL, result.workflowStatus());
        assertEquals(2, result.attempts().size());
        assertEquals(claim.sourceAnalysisId(), result.attempts().get(1).sourceAnalysisId());
        assertEquals("PENDING", approvals.review(id).approvalStatus());
    }
    @Test void invalidPlanningRetryIsBoundedAndRejectsOtherFailures() {
        UUID id = create(ScenarioType.GREENFIELD);
        analysis.analyze(id, null);
        for (int pv = 1; pv <= 3; pv++) {
            var claim = state.claim(id);
            state.fail(claim, "INVALID_RESPONSE");
            var request = new PlanningState.RetryRequest(claim.request().correlationId(), 1, pv);
            if (pv < 3) assertEquals(pv + 1, state.retry(id, request).planVersion());
            else assertThrows(InvalidStateTransitionException.class, () -> state.retry(id, request));
        }
        UUID other = create(ScenarioType.GREENFIELD);
        analysis.analyze(other, null);
        var claim = state.claim(other);
        state.fail(claim, "AUTHENTICATION");
        assertThrows(InvalidStateTransitionException.class, () -> state.retry(other,
                new PlanningState.RetryRequest(claim.request().correlationId(), 1, 1)));
    }
    private ApprovalReview prepareApproval() {
        UUID id = create(ScenarioType.GREENFIELD);
        analysis.analyze(id, null);
        planning.generate(id);
        return approvals.review(id);
    }
    private ApprovalRequest decision(ApprovalReview review, PlanApproval.Decision decision, String hash) {
        return new ApprovalRequest(review.planningAttemptId(), review.requirementVersion(), review.planVersion(), hash, decision, "Reviewed scope and risk");
    }
    @Test void approvalIsBoundToPlanAndDoesNotStartExecution() {
        var review = prepareApproval();
        assertEquals("PENDING", review.approvalStatus());
        assertTrue(review.taskPermissions().stream().allMatch(ApprovalReview.TaskPermission::planApprovalRequired));
        assertEquals(1, review.taskPermissions().stream().filter(ApprovalReview.TaskPermission::separateReleaseApprovalRequired).count());
        assertThrows(InvalidStateTransitionException.class, () -> transaction.execute(s -> approvals.requireApproved(review.workflowId())));
        var request = decision(review, PlanApproval.Decision.APPROVE, review.fingerprint());
        var result = approvals.decide(review.workflowId(), request);
        assertEquals("APPROVED", result.approvalStatus());
        assertEquals(WorkflowStatus.AWAITING_APPROVAL, result.workflowStatus());
        assertFalse(result.executionEnabled());
        assertEquals(0, tasks.countByWorkflowRunIdAndPlanVersion(review.workflowId(), 1));
        assertEquals(result, approvals.review(review.workflowId()));
        assertEquals(review.planningAttemptId(), transaction.execute(s -> approvals.requireApproved(review.workflowId()).getId()));
        assertThrows(InvalidStateTransitionException.class, () -> approvals.decide(review.workflowId(), request));
    }
    @Test void staleFingerprintAndVersionAreRejected() {
        var review = prepareApproval();
        assertThrows(InvalidStateTransitionException.class, () -> approvals.decide(review.workflowId(),
                decision(review, PlanApproval.Decision.APPROVE, "0".repeat(64))));
        assertThrows(InvalidStateTransitionException.class, () -> approvals.decide(review.workflowId(),
                new ApprovalRequest(review.planningAttemptId(), review.requirementVersion()+1, review.planVersion(), review.fingerprint(),
                        PlanApproval.Decision.APPROVE, "Stale version")));
        assertEquals("PENDING", approvals.review(review.workflowId()).approvalStatus());
    }
    @Test void rejectionIsTerminal() {
        var review = prepareApproval();
        var result = approvals.decide(review.workflowId(), decision(review, PlanApproval.Decision.REJECT, review.fingerprint()));
        assertEquals(WorkflowStatus.REJECTED, result.workflowStatus());
        assertEquals("REJECTED", result.approvalStatus());
        assertThrows(InvalidStateTransitionException.class, () -> transaction.execute(s -> approvals.requireApproved(review.workflowId())));
        assertThrows(InvalidStateTransitionException.class, () -> approvals.decide(review.workflowId(), decision(review, PlanApproval.Decision.APPROVE, review.fingerprint())));
    }
    @Test void generatedArchiveRequiresApprovedPlanAndDoesNotClaimBuildSuccess() {
        var review=prepareApproval();
        UUID id=review.workflowId();
        assertThrows(InvalidStateTransitionException.class,()->generation.generate(id));
        approvals.decide(id,decision(review,PlanApproval.Decision.APPROVE,review.fingerprint()));
        var result=generation.generate(id);
        assertEquals(WorkflowStatus.VALIDATING,result.workflowStatus());
        var attempt=result.attempts().get(0);
        assertEquals(GenerationAttempt.Status.GENERATED,attempt.status());
        assertEquals(review.planningAttemptId(),attempt.planningAttemptId());
        assertEquals(4,attempt.files().size());
        assertFalse(attempt.buildVerified());
        assertFalse(attempt.releaseAuthorized());
        assertTrue(generationState.archive(id).length>0);
        assertEquals(result,generationState.get(id));
        assertThrows(InvalidStateTransitionException.class,()->generation.generate(id));
    }
}
