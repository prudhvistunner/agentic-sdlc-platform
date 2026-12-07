package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.exception.*;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Semaphore;

@Service
public class BuildValidationService {
    public record Review(UUID generationId,int requirementVersion,int planVersion,String originalFingerprint,String reviewedFingerprint,
                         List<GeneratedArtifact.Identity> files,List<String> changedFiles,boolean executionEnabled) {}
    public record Request(UUID generationId,String reviewedFingerprint,boolean reviewedForExecution) {}
    public record Attempt(UUID id,UUID generationId,int requirementVersion,int planVersion,String fingerprint,String status,Instant startedAt,Instant completedAt,
                          Integer exitCode,Integer tests,Integer failures,Integer errors,Integer skipped,String reason,String workspace,String outputTail,boolean reviewedBuildVerified,boolean releaseAuthorized) {}
    private record Candidate(GenerationAttempt generation,GeneratedArtifact artifact,Review review) {}
    private record Claim(UUID id,GeneratedArtifact artifact) {}
    private final WorkflowRunRepository workflows; private final GenerationRepository generations; private final BuildValidationRepository builds;
    private final ArtifactCodec codec; private final LocalMavenValidation runner; private final TransactionTemplate tx;
    private final String root; private final boolean enabled; private final Semaphore slot=new Semaphore(1,true);
    public BuildValidationService(WorkflowRunRepository workflows,GenerationRepository generations,BuildValidationRepository builds,
              ArtifactCodec codec,LocalMavenValidation runner,PlatformTransactionManager manager,
              @Value("${AGENTIC_VALIDATION_SOURCE:}") String root,@Value("${AGENTIC_VALIDATION_ENABLED:false}") boolean enabled) {
        this.workflows=workflows;this.generations=generations;this.builds=builds;this.codec=codec;this.runner=runner;this.tx=new TransactionTemplate(manager);this.root=root;this.enabled=enabled;
    }
    public Review review(UUID id){return tx.execute(s->candidate(id).review());}
    private Candidate candidate(UUID id) {
        var w=workflows.findWithLockById(id).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));
        if(w.getStatus()!=WorkflowStatus.VALIDATING)throw conflict("Workflow not awaiting artifact validation");
        var g=generations.findByWorkflowIdOrderByStartedAtAsc(id).stream().filter(a->a.status==GenerationAttempt.Status.GENERATED && a.requirementVersion==w.getRequirementVersion() && a.planVersion==w.getPlanVersion()).findFirst().orElseThrow(()->conflict("No generated artifact for active plan"));
        if(root.isBlank())throw new InvalidRequestException("Configure AGENTIC_VALIDATION_SOURCE");
        var baseline=codec.read(g.artifactJson,g.id);var reviewed=ReviewedSource.read(Path.of(root),baseline);
        codec.read(codec.write(reviewed),g.id);
        var old=codec.manifest(baseline);var now=codec.manifest(reviewed);
        Map<String,String> previous=new HashMap<>(); old.forEach(f->previous.put(f.path(),f.sha256()));
        var changed=now.stream().filter(f->!f.sha256().equals(previous.get(f.path()))).map(GeneratedArtifact.Identity::path).toList();
        return new Candidate(g,reviewed,new Review(g.id,g.requirementVersion,g.planVersion,ReviewedSource.fingerprint(old),ReviewedSource.fingerprint(now),now,changed,enabled&&runner.configured()));
    }
    public Attempt execute(UUID id,Request request) {
        if(!enabled || !runner.configured())throw conflict("Local Maven execution is disabled or not configured");
        if(request==null || !request.reviewedForExecution())throw new InvalidRequestException("Explicit source execution approval required");
        if(!slot.tryAcquire())throw conflict("Local validation is busy");
        try {
            Claim claim=tx.execute(s->{
                var c=candidate(id);var r=c.review();
                if(!r.generationId().equals(request.generationId()) || !r.reviewedFingerprint().equals(request.reviewedFingerprint()))throw conflict("Reviewed source changed; review again");
                var history=builds.findByWorkflowIdOrderByStartedAtAsc(id).stream().filter(a->a.generationId.equals(r.generationId())).toList();
                if(history.stream().anyMatch(a->a.status.equals("RUNNING") || (a.status.equals("PASSED") && a.fingerprint.equals(r.reviewedFingerprint()))))throw conflict("Build already running or passed for this fingerprint");
                if(history.size()>=3)throw conflict("Maximum three build attempts reached");
                var a=builds.save(new BuildValidationAttempt(id,c.generation(),r.reviewedFingerprint(),codec.write(c.artifact())));return new Claim(a.id,c.artifact());
            });
            var result=runner.run(claim.id(),claim.artifact());
            return tx.execute(s->{
                var w=workflows.findWithLockById(id).orElseThrow();var a=builds.findById(claim.id()).orElseThrow();
                if(!a.status.equals("RUNNING") || w.getStatus()!=WorkflowStatus.VALIDATING || w.getRequirementVersion()!=a.requirementVersion || w.getPlanVersion()!=a.planVersion)throw conflict("Stale validation result");
                a.status=result.status();a.completedAt=Instant.now();a.exitCode=result.exitCode();a.tests=result.tests();a.failures=result.failures();a.errors=result.errors();a.skipped=result.skipped();a.reason=result.reason();a.workspace=result.workspace();a.outputTail=result.outputTail();return view(a);
            });
        } finally {slot.release();}
    }
    public List<Attempt> history(UUID id){return tx.execute(s->{if(!workflows.existsById(id))throw new ResourceNotFoundException("Workflow not found");return builds.findByWorkflowIdOrderByStartedAtAsc(id).stream().map(BuildValidationService::view).toList();});}
    @EventListener(ApplicationReadyEvent.class)
    public void recover(){tx.executeWithoutResult(s->{for(var a:builds.findByStatus("RUNNING")){a.status="INTERRUPTED";a.reason="APPLICATION_RESTART";a.completedAt=Instant.now();}});}
    private static Attempt view(BuildValidationAttempt a){return new Attempt(a.id,a.generationId,a.requirementVersion,a.planVersion,a.fingerprint,a.status,a.startedAt,a.completedAt,a.exitCode,a.tests,a.failures,a.errors,a.skipped,a.reason,a.workspace,a.outputTail,a.status.equals("PASSED"),false);}
    private static InvalidStateTransitionException conflict(String s){return new InvalidStateTransitionException(s);}
}
