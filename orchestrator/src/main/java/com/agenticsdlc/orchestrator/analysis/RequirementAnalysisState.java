package com.agenticsdlc.orchestrator.analysis;

import com.agenticsdlc.orchestrator.ai.*;
import com.agenticsdlc.orchestrator.exception.*;
import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.repository.*;
import com.agenticsdlc.orchestrator.workflow.WorkflowLifecycleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class RequirementAnalysisState {
    private static final int MAX_ROUNDS = 3;
    private final WorkflowRunRepository workflows;
    private final WorkflowTaskRepository tasks;
    private final RequirementAnalysisRepository attempts;
    private final WorkflowLifecycleService lifecycle;
    private final AnalysisJson json;
    private final AiProperties properties;

    public RequirementAnalysisState(WorkflowRunRepository workflows, WorkflowTaskRepository tasks,
            RequirementAnalysisRepository attempts, WorkflowLifecycleService lifecycle, AnalysisJson json,
            AiProperties properties) {
        this.workflows = workflows;
        this.tasks = tasks;
        this.attempts = attempts;
        this.lifecycle = lifecycle;
        this.json = json;
        this.properties = properties;
    }

    record Claim(UUID workflowId, int requirementVersion, AiRequest request) { }

    @Transactional
    public Claim claim(UUID workflowId, ClarificationRequest clarification) {
        if (!properties.enabled()) throw new AiExecutionException(AiFailureCategory.DISABLED, UUID.randomUUID(), null);
        WorkflowRun workflow = lock(workflowId);
        if (tasks.countByWorkflowRunIdAndPlanVersion(workflowId, workflow.getPlanVersion()) != 0)
            throw conflict("Analysis requires a workflow without a registered execution plan");
        List<RequirementAnalysisAttempt> history = attempts.findByWorkflowIdOrderByRequirementVersionAsc(workflowId);
        List<ClarificationAnswer> currentAnswers = new ArrayList<>();
        List<ClarificationAnswer> allAnswers = new ArrayList<>();
        int version = workflow.getRequirementVersion();
        if (clarification == null) {
            if (workflow.getStatus() != WorkflowStatus.CREATED || !history.isEmpty())
                throw conflict("Initial analysis requires a new workflow");
        } else {
            if (workflow.getStatus() != WorkflowStatus.AWAITING_CLARIFICATION || history.isEmpty()
                    || clarification.requirementVersion() != version || version >= MAX_ROUNDS)
                throw conflict("Clarification is not valid for the current requirement version");
            RequirementAnalysisAttempt prior = history.get(history.size() - 1);
            if (prior.getRequirementVersion() != version || prior.getStatus() != RequirementAnalysisAttempt.Status.SUCCEEDED)
                throw conflict("No completed analysis is available for clarification");
            List<String> questions = json.parse(prior.getResultJson(), prior.getId()).clarificationQuestions();
            if (clarification.answers() == null || questions.isEmpty() || clarification.answers().size() != questions.size())
                throw new InvalidRequestException("Supply exactly one answer per clarification question, in order");
            for (int i = 0; i < questions.size(); i++) {
                String answer = clarification.answers().get(i);
                if (answer == null || answer.isBlank() || answer.length() > 600 || answer.indexOf('\0') >= 0)
                    throw new InvalidRequestException("Each clarification answer must be nonblank and at most 600 characters");
                currentAnswers.add(new ClarificationAnswer(questions.get(i), answer.strip()));
            }
            for (var past : history) allAnswers.addAll(json.readAnswers(past.getAnswersJson()));
            version++;
        }
        allAnswers.addAll(currentAnswers);
        String prompt = RequirementPrompt.build(json, workflow.getOriginalRequirement(), workflow.getScenarioType(), allAnswers);
        if (prompt.getBytes(StandardCharsets.UTF_8).length > properties.maxPromptBytes())
            throw new InvalidRequestException("Requirement and clarification history exceed the configured AI prompt budget");
        UUID correlation = UUID.randomUUID();
        workflow.setRequirementVersion(version);
        lifecycle.transition(workflow, WorkflowStatus.ANALYZING);
        attempts.save(new RequirementAnalysisAttempt(correlation, workflowId, version, json.write(currentAnswers)));
        return new Claim(workflowId, version, new AiRequest(correlation, prompt));
    }

    @Transactional
    public void complete(Claim claim, AiResponse response, RequirementAnalysis analysis) {
        WorkflowRun workflow = lock(claim.workflowId());
        RequirementAnalysisAttempt attempt = active(claim, workflow);
        if (!response.correlationId().equals(claim.request().correlationId()))
            throw new AiExecutionException(AiFailureCategory.INVALID_RESPONSE, claim.request().correlationId(), null);
        attempt.succeed(json.write(analysis), response.provider(), response.duration().toMillis());
        if (analysis.clarificationQuestions().isEmpty()) {
            workflow.setNormalizedRequirement(analysis.normalizedRequirement());
            lifecycle.transition(workflow, WorkflowStatus.PLANNING);
        } else if (claim.requirementVersion() >= MAX_ROUNDS) {
            lifecycle.transition(workflow, WorkflowStatus.SAFE_STOPPED);
            workflow.setFailureReason("Unresolved ambiguity after maximum clarification rounds");
        } else {
            lifecycle.transition(workflow, WorkflowStatus.AWAITING_CLARIFICATION);
        }
    }

    @Transactional
    public void fail(Claim claim, String category) {
        WorkflowRun workflow = lock(claim.workflowId());
        RequirementAnalysisAttempt attempt = attempts.findById(claim.request().correlationId()).orElseThrow();
        if (attempt.getStatus() != RequirementAnalysisAttempt.Status.RUNNING) return;
        active(claim, workflow);
        attempt.fail(category, false);
        lifecycle.fail(workflow, "Requirement analysis failed: " + category);
    }

    @Transactional
    public void reconcile(UUID workflowId) {
        WorkflowRun workflow = lock(workflowId);
        if (workflow.getStatus() != WorkflowStatus.ANALYZING) return;
        for (var attempt : attempts.findByWorkflowIdOrderByRequirementVersionAsc(workflowId)) {
            if (attempt.getStatus() == RequirementAnalysisAttempt.Status.RUNNING)
                attempt.fail("APPLICATION_RESTART", true);
        }
        lifecycle.transition(workflow, WorkflowStatus.SAFE_STOPPED);
        workflow.setFailureReason("Requirement analysis interrupted by application restart");
    }

    @Transactional(readOnly = true)
    public RequirementAnalysisResponse get(UUID workflowId) {
        WorkflowRun workflow = workflows.findById(workflowId).orElseThrow(() -> missing(workflowId));
        return new RequirementAnalysisResponse(workflowId, workflow.getStatus(), workflow.getRequirementVersion(),
                attempts.findByWorkflowIdOrderByRequirementVersionAsc(workflowId).stream().map(a ->
                        new RequirementAnalysisResponse.Round(a.getId(), a.getRequirementVersion(), a.getStatus(),
                                json.readAnswers(a.getAnswersJson()), a.getResultJson() == null ? null : json.parse(a.getResultJson(), a.getId()),
                                a.getProvider(), a.getDurationMs(), a.getFailureCategory(), a.getStartedAt(), a.getCompletedAt())).toList());
    }

    private RequirementAnalysisAttempt active(Claim claim, WorkflowRun workflow) {
        RequirementAnalysisAttempt attempt = attempts.findById(claim.request().correlationId()).orElseThrow();
        if (workflow.getStatus() != WorkflowStatus.ANALYZING || workflow.getRequirementVersion() != claim.requirementVersion()
                || !attempt.getWorkflowId().equals(workflow.getId()) || attempt.getRequirementVersion() != claim.requirementVersion()
                || attempt.getStatus() != RequirementAnalysisAttempt.Status.RUNNING)
            throw conflict("Stale requirement analysis result");
        return attempt;
    }
    private WorkflowRun lock(UUID id) { return workflows.findWithLockById(id).orElseThrow(() -> missing(id)); }
    private static ResourceNotFoundException missing(UUID id) { return new ResourceNotFoundException("Workflow " + id + " was not found"); }
    private static InvalidStateTransitionException conflict(String message) { return new InvalidStateTransitionException(message); }
}
