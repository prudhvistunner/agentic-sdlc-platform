package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.exception.*;
import com.agenticsdlc.orchestrator.governance.PlanApprovalService;
import com.agenticsdlc.orchestrator.governance.PlanApprovalRepository;
import com.agenticsdlc.orchestrator.governance.PlanApproval;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;

/** An explicitly limited release-candidate source handoff, not a deployment or full SDLC completion. */
@Service
public class PrototypeHandoffService {
    static final List<String> LIMITATIONS=List.of(
        "Local prototype source handoff only; no deployment or production authorization.",
        "AI-planned implementation tasks have not been independently executed by the verification DAG.",
        "Five independent security tests are not comprehensive security or dependency vulnerability assurance.",
        "Performance is operator-attested mixed workload evidence, not sustained successful redirect throughput.",
        "Documentation verification is structural; runtime rollback and complete three-scenario validation remain outstanding.");
    public record Request(UUID buildId,UUID verificationId,String fingerprint,String reviewDigest,String decision,String rationale,boolean acceptPrototypeLimitations) {}
    public record Decision(UUID id,UUID buildId,UUID verificationId,int requirementVersion,int planVersion,String fingerprint,String reviewDigest,String decision,String rationale,String operator,Instant decidedAt) {}
    public record Review(UUID workflowId,int requirementVersion,int planVersion,UUID planningAttemptId,String planFingerprint,UUID generationId,UUID buildId,UUID verificationId,String fingerprint,String probeHash,String reviewDigest,List<GeneratedArtifact.Identity> files,int applicationTests,List<String> limitations,Decision priorDecision,boolean prototypeHandoffAuthorized,boolean releaseAuthorized) {}
    private record Candidate(Review review,GeneratedArtifact artifact) {}
    private final WorkflowRunRepository workflows;private final BuildValidationRepository builds;private final GenerationRepository generations;
    private final VerificationRepository verification;private final PrototypeHandoffRepository decisions;private final PlanApprovalService approvals;private final PlanApprovalRepository planDecisions;private final ArtifactCodec codec;private final ObjectMapper json;
    public PrototypeHandoffService(WorkflowRunRepository workflows,BuildValidationRepository builds,GenerationRepository generations,VerificationRepository verification,PrototypeHandoffRepository decisions,PlanApprovalService approvals,PlanApprovalRepository planDecisions,ArtifactCodec codec,ObjectMapper json){
        this.workflows=workflows;this.builds=builds;this.generations=generations;this.verification=verification;this.decisions=decisions;this.approvals=approvals;this.planDecisions=planDecisions;this.codec=codec;this.json=json;
    }
    @Transactional public Review review(UUID id,UUID verificationId){return candidate(id,verificationId).review();}
    @Transactional public Review decide(UUID id,Request req){
        if(req==null||req.verificationId()==null||req.buildId()==null||!Set.of("APPROVE","REJECT").contains(Objects.toString(req.decision(),""))||req.rationale()==null||req.rationale().isBlank()||req.rationale().length()>1000||("APPROVE".equals(req.decision())&&!req.acceptPrototypeLimitations()))throw new InvalidRequestException("Decision, exact candidate identifiers, rationale and explicit prototype limitation acceptance for approval are required");
        var r=candidate(id,req.verificationId()).review();
        if(r.priorDecision()!=null)throw conflict("A handoff decision already exists for the active plan");
        if(!r.buildId().equals(req.buildId())||!r.fingerprint().equals(req.fingerprint())||!r.reviewDigest().equals(req.reviewDigest()))throw conflict("Stale handoff review; review the candidate again");
        decisions.saveAndFlush(new PrototypeHandoffDecision(r,req));
        return candidate(id,req.verificationId()).review();
    }
    @Transactional public byte[] archive(UUID id,UUID verificationId){
        var c=candidate(id,verificationId);if(!c.review().prototypeHandoffAuthorized())throw conflict("Separate prototype handoff approval required");
        return codec.zip(c.artifact());
    }
    @Transactional(readOnly=true) public List<Decision> history(UUID id){
        if(!workflows.existsById(id))throw new ResourceNotFoundException("Workflow not found");
        return decisions.findByWorkflowIdOrderByDecidedAtAsc(id).stream().map(PrototypeHandoffService::view).toList();
    }
    private Candidate candidate(UUID id,UUID verificationId){
        if(verificationId==null)throw new InvalidRequestException("Verification ID required");
        var w=workflows.findWithLockById(id).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));
        if(w.getStatus()!=WorkflowStatus.VALIDATING)throw conflict("Workflow not at the prototype handoff boundary");
        var v=verification.findById(verificationId).orElseThrow(()->conflict("Verification not found"));
        if(!id.equals(v.workflowId)||w.getRequirementVersion()!=v.requirementVersion||w.getPlanVersion()!=v.planVersion||!"PASSED".equals(v.status)||v.completedAt==null)throw conflict("Verification is not a passed active-plan run");
        var b=builds.findById(v.buildId).orElseThrow(()->conflict("Build not found"));
        if(!id.equals(b.workflowId)||b.requirementVersion!=v.requirementVersion||b.planVersion!=v.planVersion||!v.fingerprint.equals(b.fingerprint)||!"PASSED".equals(b.status)||b.completedAt==null||!Integer.valueOf(0).equals(b.exitCode)||b.tests==null||b.tests<1||!Integer.valueOf(0).equals(b.failures)||!Integer.valueOf(0).equals(b.errors)||!Integer.valueOf(0).equals(b.skipped))throw conflict("Successful matching build required");
        if(builds.findByWorkflowIdOrderByStartedAtAsc(id).stream().anyMatch(a->a.requirementVersion==v.requirementVersion&&a.planVersion==v.planVersion&&"RUNNING".equals(a.status)))throw conflict("Build in progress");
        var g=generations.findById(b.generationId).orElseThrow(()->conflict("Generation not found"));
        var a=approvals.review(id);
        if(!"APPROVED".equals(a.approvalStatus())||!id.equals(g.workflowId)||g.status!=GenerationAttempt.Status.GENERATED||g.requirementVersion!=v.requirementVersion||g.planVersion!=v.planVersion||!a.planningAttemptId().equals(g.planningAttemptId))throw conflict("Approved generation lineage required");
        var approval=planDecisions.findById(a.planningAttemptId()).orElseThrow(()->conflict("Missing plan approval"));
        if(approval.getDecision()!=PlanApproval.Decision.APPROVE||!id.equals(approval.getWorkflowId())||approval.getRequirementVersion()!=v.requirementVersion||approval.getPlanVersion()!=v.planVersion||!a.fingerprint().equals(approval.getFingerprint()))throw conflict("Plan approval does not match active proposal");
        List<VerificationDag.Node> nodes;
        try{nodes=json.readValue(v.nodesJson,new TypeReference<List<VerificationDag.Node>>(){});}catch(Exception e){throw conflict("Invalid verification evidence");}
        if(!allPassed(nodes))throw conflict("Every verification gate must have passed");
        var artifact=codec.read(b.snapshotJson,b.id);var files=codec.manifest(artifact);
        if(!b.fingerprint.equals(ReviewedSource.fingerprint(files)))throw conflict("Reviewed source integrity mismatch");
        String digest=digest(id.toString(),Integer.toString(v.requirementVersion),Integer.toString(v.planVersion),a.fingerprint(),g.id.toString(),b.id.toString(),v.id.toString(),b.fingerprint,v.probeHash,v.nodesJson,Integer.toString(b.tests),String.join("\n",LIMITATIONS));
        var prior=decisions.findByWorkflowIdAndRequirementVersionAndPlanVersion(id,v.requirementVersion,v.planVersion).map(PrototypeHandoffService::view).orElse(null);
        boolean authorized=prior!=null&&"APPROVE".equals(prior.decision())&&digest.equals(prior.reviewDigest());
        return new Candidate(new Review(id,v.requirementVersion,v.planVersion,a.planningAttemptId(),a.fingerprint(),g.id,b.id,v.id,b.fingerprint,v.probeHash,digest,files,b.tests,LIMITATIONS,prior,authorized,false),artifact);
    }
    static boolean allPassed(List<VerificationDag.Node> nodes){
        if(nodes==null||nodes.size()!=VerificationDag.Step.values().length)return false;
        var byStep=new EnumMap<VerificationDag.Step,VerificationDag.Node>(VerificationDag.Step.class);
        for(var n:nodes){if(n==null||n.step()==null||byStep.put(n.step(),n)!=null||!"PASSED".equals(n.status())||n.startedAt()==null||n.completedAt()==null||n.completedAt().isBefore(n.startedAt())||n.evidence()==null||n.evidence().isBlank())return false;}
        for(var expected:VerificationDag.initial()){
            var actual=byStep.get(expected.step());if(actual==null||!expected.dependsOn().equals(actual.dependsOn()))return false;
            for(var dep:actual.dependsOn())if(actual.startedAt().isBefore(byStep.get(dep).completedAt()))return false;
        }return true;
    }
    static String digest(String... fields){try{var d=MessageDigest.getInstance("SHA-256");for(String f:fields){byte[] bytes=f.getBytes(StandardCharsets.UTF_8);d.update(ByteBuffer.allocate(4).putInt(bytes.length).array());d.update(bytes);}return HexFormat.of().formatHex(d.digest());}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    private static Decision view(PrototypeHandoffDecision d){return new Decision(d.id,d.buildId,d.verificationId,d.requirementVersion,d.planVersion,d.fingerprint,d.reviewDigest,d.decision,d.rationale,"local-operator",d.decidedAt);}
    private static InvalidStateTransitionException conflict(String s){return new InvalidStateTransitionException(s);}
}
