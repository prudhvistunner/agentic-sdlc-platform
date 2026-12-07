package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.ai.*;
import com.agenticsdlc.orchestrator.analysis.*;
import com.agenticsdlc.orchestrator.exception.*;
import com.agenticsdlc.orchestrator.governance.PlanApprovalService;
import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.planning.PlanJson;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.agenticsdlc.orchestrator.workflow.WorkflowLifecycleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class GenerationState {
    private final WorkflowRunRepository workflows;
    private final PlanApprovalService approvals;
    private final RequirementAnalysisRepository analyses;
    private final AnalysisJson analysisJson;
    private final PlanJson plans;
    private final GenerationRepository attempts;
    private final ArtifactCodec codec;
    private final WorkflowLifecycleService lifecycle;
    private final AiProperties properties;
    public GenerationState(WorkflowRunRepository workflows, PlanApprovalService approvals, RequirementAnalysisRepository analyses,
            AnalysisJson analysisJson, PlanJson plans, GenerationRepository attempts, ArtifactCodec codec,
            WorkflowLifecycleService lifecycle, AiProperties properties) {
        this.workflows=workflows; this.approvals=approvals; this.analyses=analyses; this.analysisJson=analysisJson;
        this.plans=plans; this.attempts=attempts; this.codec=codec; this.lifecycle=lifecycle; this.properties=properties;
    }
    record Claim(UUID workflowId, UUID planId, int rv, int pv, AiRequest request) { }
    @Transactional
    public Claim claim(UUID id) {
        WorkflowRun w=lock(id);
        if(w.getScenarioType()==ScenarioType.BROWNFIELD) throw conflict("Brownfield artifact modification is not yet enabled");
        if(!properties.enabled()) throw new AiExecutionException(AiFailureCategory.DISABLED,UUID.randomUUID(),null);
        var p=approvals.requireApproved(id);
        if(attempts.findByPlanningAttemptId(p.getId()).isPresent()) throw conflict("Generation already requested for this proposal");
        var a=analyses.findById(p.getSourceAnalysisId()).orElseThrow(()->conflict("Approved source analysis is missing"));
        if(!a.getWorkflowId().equals(id) || a.getRequirementVersion()!=w.getRequirementVersion()
                || a.getStatus()!=RequirementAnalysisAttempt.Status.SUCCEEDED) throw conflict("Approved source analysis is stale");
        String prompt=GenerationPrompt.build(analysisJson.parse(a.getResultJson(),a.getId()),plans.readStored(p.getProposalJson()));
        if(prompt.getBytes(StandardCharsets.UTF_8).length>properties.maxPromptBytes())
            throw new InvalidRequestException("Generation prompt exceeds configured budget; configure up to 12000 bytes");
        UUID correlation=UUID.randomUUID();
        attempts.save(new GenerationAttempt(correlation,id,p.getId(),w.getRequirementVersion(),w.getPlanVersion()));
        lifecycle.transition(w,WorkflowStatus.RUNNING);
        return new Claim(id,p.getId(),w.getRequirementVersion(),w.getPlanVersion(),new AiRequest(correlation,prompt));
    }
    @Transactional
    public void complete(Claim c,AiResponse response,GeneratedArtifact artifact) {
        WorkflowRun w=lock(c.workflowId());
        GenerationAttempt a=active(c,w);
        if(!c.request().correlationId().equals(response.correlationId()) || response.provider().isBlank() || response.provider().length()>128)
            throw new AiExecutionException(AiFailureCategory.INVALID_RESPONSE,c.request().correlationId(),null);
        String stored=codec.write(artifact);
        codec.read(stored,a.id);
        a.generated(stored,response.provider(),response.duration().toMillis());
        lifecycle.transition(w,WorkflowStatus.VALIDATING);
    }
    @Transactional
    public void fail(Claim c,String category) {
        WorkflowRun w=lock(c.workflowId());
        var a=attempts.findById(c.request().correlationId()).orElseThrow();
        if(a.status!=GenerationAttempt.Status.RUNNING) return;
        if(w.getStatus()!=WorkflowStatus.RUNNING) { a.fail("WORKFLOW_STOPPED",true); return; }
        active(c,w).fail(category,false);
        lifecycle.fail(w,"Artifact generation failed: "+category);
    }
    @Transactional
    public void reconcile(UUID id,UUID correlation) {
        WorkflowRun w=lock(id);
        var a=attempts.findById(correlation).orElseThrow();
        if(a.status!=GenerationAttempt.Status.RUNNING || !a.workflowId.equals(id)) return;
        a.fail("APPLICATION_RESTART",true);
        if(w.getStatus()==WorkflowStatus.RUNNING && w.getPlanVersion()==a.planVersion && w.getRequirementVersion()==a.requirementVersion) {
            lifecycle.transition(w,WorkflowStatus.SAFE_STOPPED); w.setFailureReason("Artifact generation interrupted by restart");
        }
    }
    @Transactional(readOnly=true)
    public boolean awaitingArtifactValidation(UUID id,int rv,int pv) {
        return attempts.findByWorkflowIdOrderByStartedAtAsc(id).stream().anyMatch(a->a.status==GenerationAttempt.Status.GENERATED
                && a.requirementVersion==rv && a.planVersion==pv);
    }
    @Transactional(readOnly=true)
    public GenerationResponse get(UUID id) {
        var w=workflows.findById(id).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));
        return new GenerationResponse(id,w.getStatus(),attempts.findByWorkflowIdOrderByStartedAtAsc(id).stream().map(a->{
            var artifact=a.artifactJson==null?null:codec.read(a.artifactJson,a.id);
            return new GenerationResponse.Attempt(a.id,a.planningAttemptId,a.requirementVersion,a.planVersion,a.status,a.provider,a.durationMs,
                a.failureCategory,a.startedAt,a.completedAt,artifact==null?List.of():codec.manifest(artifact),artifact==null?List.of():artifact.limitations(),false,false);
        }).toList());
    }
    @Transactional(readOnly=true)
    public byte[] archive(UUID id) {
        var w=workflows.findById(id).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));
        var a=attempts.findByWorkflowIdOrderByStartedAtAsc(id).stream().filter(x->x.requirementVersion==w.getRequirementVersion()
                && x.planVersion==w.getPlanVersion() && x.status==GenerationAttempt.Status.GENERATED).findFirst()
                .orElseThrow(()->conflict("No generated artifacts for active plan"));
        return codec.zip(codec.read(a.artifactJson,a.id));
    }
    private GenerationAttempt active(Claim c,WorkflowRun w) {
        var a=attempts.findById(c.request().correlationId()).orElseThrow();
        if(w.getStatus()!=WorkflowStatus.RUNNING || w.getRequirementVersion()!=c.rv() || w.getPlanVersion()!=c.pv()
                || !a.workflowId.equals(w.getId()) || !a.planningAttemptId.equals(c.planId()) || a.status!=GenerationAttempt.Status.RUNNING)
            throw conflict("Stale generation result");
        return a;
    }
    private WorkflowRun lock(UUID id){return workflows.findWithLockById(id).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));}
    private static InvalidStateTransitionException conflict(String message){return new InvalidStateTransitionException(message);}
}
