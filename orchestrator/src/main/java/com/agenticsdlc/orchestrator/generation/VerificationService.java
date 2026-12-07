package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.exception.*;
import com.agenticsdlc.orchestrator.governance.PlanApprovalService;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static com.agenticsdlc.orchestrator.generation.VerificationDag.*;

@Service
public class VerificationService {
    public record Request(UUID buildId,String reviewedFingerprint,boolean authorizeProbeExecution) {}
    public record View(UUID id,UUID buildId,String fingerprint,int requirementVersion,int planVersion,String probeHash,String status,Instant startedAt,Instant completedAt,List<Node> nodes,boolean releaseAuthorized) {}
    private record Claim(UUID id,UUID workflowId,GeneratedArtifact artifact,String fingerprint,String probe,List<PerformanceEvidence> performance) {}
    private record Outcome(boolean passed,String evidence) {}
    private static final String PROBE_PATH="src/test/java/com/example/shortener/IndependentSecurityProbeTest.java";
    private final WorkflowRunRepository workflows;private final BuildValidationRepository builds;private final VerificationRepository runs;
    private final PerformanceEvidenceRepository performance;private final PlanApprovalService approvals;private final ArtifactCodec codec;private final LocalMavenValidation maven;
    private final ObjectMapper json;private final TransactionTemplate tx;private final boolean enabled;private final Semaphore slot=new Semaphore(1);
    public VerificationService(WorkflowRunRepository workflows,BuildValidationRepository builds,VerificationRepository runs,PerformanceEvidenceRepository performance,PlanApprovalService approvals,ArtifactCodec codec,LocalMavenValidation maven,ObjectMapper json,PlatformTransactionManager manager,@Value("${AGENTIC_VALIDATION_ENABLED:false}") boolean enabled){
        this.workflows=workflows;this.builds=builds;this.runs=runs;this.performance=performance;this.approvals=approvals;this.codec=codec;this.maven=maven;this.json=json;this.tx=new TransactionTemplate(manager);this.enabled=enabled;
    }
    public View execute(UUID workflowId,Request request){
        if(!enabled||!maven.configured())throw conflict("Local Maven verification disabled or not configured");
        if(request==null||request.buildId()==null||!request.authorizeProbeExecution())throw new InvalidRequestException("Explicit independent probe execution consent required");
        if(!slot.tryAcquire())throw conflict("Verification is busy");
        ExecutorService pool=Executors.newFixedThreadPool(3);Claim claim=null;
        try {
            claim=tx.execute(s->admit(workflowId,request)); final Claim c=claim;
            while(true){
                var nodes=tx.execute(s->read(runs.findById(c.id()).orElseThrow().nodesJson));
                var ready=ready(nodes);if(ready.isEmpty())break;
                List<Callable<Void>> batch=ready.stream().<Callable<Void>>map(step->()->{executeNode(c,step);return null;}).toList();
                for(var result:pool.invokeAll(batch))result.get();
            }
            return tx.execute(s->finish(c));
        }catch(InterruptedException e){pool.shutdownNow();try{if(claim!=null)interrupt(claim,"REQUEST_INTERRUPTED");}finally{Thread.currentThread().interrupt();}throw conflict("Verification interrupted");}
        catch(ExecutionException e){if(claim!=null)interrupt(claim,"NODE_PERSISTENCE_OR_EXECUTION_FAILURE");throw conflict("Verification safely stopped");}
        catch(RuntimeException e){if(claim!=null)interrupt(claim,"VERIFICATION_ABORTED");throw e;}
        finally{pool.shutdownNow();slot.release();}
    }
    private Claim admit(UUID id,Request request){
        var w=workflows.findWithLockById(id).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));
        var b=builds.findById(request.buildId()).orElseThrow(()->conflict("Verified build missing"));
        if(w.getStatus()!=WorkflowStatus.VALIDATING||!id.equals(b.workflowId)||b.requirementVersion!=w.getRequirementVersion()||b.planVersion!=w.getPlanVersion()||!"PASSED".equals(b.status)||!b.fingerprint.equals(request.reviewedFingerprint())||!Integer.valueOf(0).equals(b.exitCode)||b.tests==null||b.tests<1||!Integer.valueOf(0).equals(b.failures)||!Integer.valueOf(0).equals(b.errors)||!Integer.valueOf(0).equals(b.skipped))throw conflict("Build is not a successful active-plan build");
        if(!approvals.review(id).approvalStatus().equals("APPROVED"))throw conflict("Active plan is not approved");
        var history=runs.findByWorkflowIdOrderByStartedAtAsc(id).stream().filter(r->r.buildId.equals(b.id)).toList();
        if(history.size()>=3||history.stream().anyMatch(r->r.status.equals("RUNNING")||r.status.equals("PASSED")))throw conflict("Verification running, passed or retry limit reached");
        var artifact=codec.read(b.snapshotJson,b.id);String probe=probeSource();
        if(artifact.files().stream().anyMatch(f->f.path().equalsIgnoreCase(PROBE_PATH)))throw conflict("Independent probe path collision");
        var r=runs.save(new VerificationRun(b,sha(probe),write(initial())));
        return new Claim(r.id,id,artifact,b.fingerprint,probe,performance.findByWorkflowIdOrderByRecordedAtAsc(id).stream().filter(p->p.buildId.equals(b.id)&&p.fingerprint.equals(b.fingerprint)).toList());
    }
    private void executeNode(Claim c,Step step){
        tx.executeWithoutResult(s->{var r=active(c);var nodes=read(r.nodesJson);if(!ready(nodes).contains(step))throw conflict("Dependency gate denied");r.nodesJson=write(replace(nodes,get(nodes,step).running()));});
        Outcome result;try{result=check(c,step);}catch(RuntimeException e){result=new Outcome(false,"CHECK_ERROR_"+e.getClass().getSimpleName());}final Outcome o=result;
        tx.executeWithoutResult(s->{var r=active(c);var nodes=read(r.nodesJson);var n=get(nodes,step);if(!n.status().equals("RUNNING"))throw conflict("Stale node result");r.nodesJson=write(replace(nodes,n.finished(o.passed(),o.evidence())));});
    }
    private Outcome check(Claim c,Step step){return switch(step){
        case ARTIFACT_INTEGRITY -> {var files=codec.manifest(c.artifact());boolean ok=ReviewedSource.fingerprint(files).equals(c.fingerprint());yield new Outcome(ok,"Recomputed reviewed snapshot fingerprint; files="+files.size());}
        case SECURITY_PROBE -> {var files=new ArrayList<>(c.artifact().files());files.add(new GeneratedArtifact.File(PROBE_PATH,c.probe()));var r=maven.runSecurityProbe(c.id(),new GeneratedArtifact(files,c.artifact().limitations()));yield new Outcome(r.status().equals("PASSED"),"Independent Maven security suite: status="+r.status()+", exit="+r.exitCode()+", tests="+r.tests()+", failures="+r.failures()+", errors="+r.errors()+", skipped="+r.skipped()+", reason="+r.reason()+", workspace="+r.workspace());}
        case DOCUMENTATION_CHECK -> {String readme=c.artifact().files().stream().filter(f->f.path().equals("README.md")).map(GeneratedArtifact.File::content).findFirst().orElse("").toLowerCase(Locale.ROOT);var absent=List.of("mvn", "limitations", "local", "api", "password").stream().filter(x->!readme.contains(x)).toList();yield new Outcome(absent.isEmpty(),"README structural markers only; missing="+absent);}
        case PERFORMANCE_EVIDENCE_CHECK -> {boolean ok=c.performance().stream().anyMatch(p->{try{return sha(p.transcript).equals(p.transcriptHash)&&EvidenceTranscript.parse(p.transcript,p.scheduledRps,p.scheduledSeconds).mixedPassed(p.seededLinks,p.scheduledRps,p.scheduledSeconds);}catch(RuntimeException e){return false;}});yield new Outcome(ok,"Operator-attested mixed workload evidence re-parsed; matching records="+c.performance().size()+"; not independently measured or all-redirect throughput");}
        case VERIFICATION_JOIN -> new Outcome(true,"All predecessor gates passed; verification only; release remains blocked");
    };}
    private VerificationRun active(Claim c){var w=workflows.findWithLockById(c.workflowId()).orElseThrow();var r=runs.findById(c.id()).orElseThrow();if(!r.status.equals("RUNNING")||w.getStatus()!=WorkflowStatus.VALIDATING||w.getPlanVersion()!=r.planVersion||w.getRequirementVersion()!=r.requirementVersion)throw conflict("Stale verification run");return r;}
    private View finish(Claim c){var r=active(c);var nodes=read(r.nodesJson);boolean passed=nodes.stream().allMatch(n->n.status().equals("PASSED"));r.status=passed?"PASSED":"FAILED";r.nodesJson=write(stop(nodes,"UPSTREAM_GATE_FAILED"));r.completedAt=Instant.now();return view(r);}
    private void interrupt(Claim c,String reason){tx.executeWithoutResult(s->{workflows.findWithLockById(c.workflowId()).orElseThrow();var r=runs.findById(c.id()).orElseThrow();if(r.status.equals("RUNNING")){r.status="INTERRUPTED";r.nodesJson=write(stop(read(r.nodesJson),reason));r.completedAt=Instant.now();}});}
    @EventListener(ApplicationReadyEvent.class) public void recover(){for(var r:runs.findByStatus("RUNNING"))tx.executeWithoutResult(s->{workflows.findWithLockById(r.workflowId).orElseThrow();var current=runs.findById(r.id).orElseThrow();if(current.status.equals("RUNNING")){current.status="INTERRUPTED";current.nodesJson=write(stop(read(current.nodesJson),"APPLICATION_RESTART"));current.completedAt=Instant.now();}});}
    public List<View> history(UUID id){return tx.execute(s->{if(!workflows.existsById(id))throw new ResourceNotFoundException("Workflow not found");return runs.findByWorkflowIdOrderByStartedAtAsc(id).stream().map(this::view).toList();});}
    private View view(VerificationRun r){return new View(r.id,r.buildId,r.fingerprint,r.requirementVersion,r.planVersion,r.probeHash,r.status,r.startedAt,r.completedAt,read(r.nodesJson),false);}
    private String write(List<Node> n){try{return json.writeValueAsString(n);}catch(Exception e){throw new IllegalStateException("Verification serialization",e);}}
    private List<Node> read(String s){try{return json.readValue(s,new TypeReference<List<Node>>(){});}catch(Exception e){throw new IllegalStateException("Verification deserialization",e);}}
    private static String probeSource(){try(var in=VerificationService.class.getResourceAsStream("/verification/IndependentSecurityProbeTest.java")){if(in==null)throw new IllegalStateException("Probe resource missing");return new String(in.readAllBytes(),StandardCharsets.UTF_8);}catch(java.io.IOException e){throw new IllegalStateException("Probe read failed",e);}}
    private static String sha(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    private static InvalidStateTransitionException conflict(String message){return new InvalidStateTransitionException(message);}
}
