package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.analysis.RequirementAnalysisRepository;
import com.agenticsdlc.orchestrator.planning.PlanningRepository;
import com.agenticsdlc.orchestrator.governance.PlanApprovalRepository;
import com.agenticsdlc.orchestrator.exception.*;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

@Service
public class WorkflowEvidenceService {
    public record Submit(UUID buildId,String reviewedFingerprint,int seededLinks,int scheduledRps,int scheduledSeconds,
                         String transcript,boolean operatorAttests) {}
    public record Event(String stage,UUID id,int requirementVersion,Integer planVersion,String status,Instant startedAt,Instant completedAt,Long elapsedMs,String failureCategory) {}
    public record Performance(UUID id,UUID buildId,String fingerprint,Instant recordedAt,String provenance,String transcriptHash,
                              int seededLinks,int scheduledRps,int scheduledSeconds,int requests,int completed,int redirects,int notFound,
                              int unexpected,double redirectP95,boolean mixedWorkloadTargetMet,boolean sustainedRedirectThroughputVerified,String transcript) {}
    public record StageMetrics(int successful,int unsuccessful,int running,Double successRate) {}
    public record Metrics(Map<String,StageMetrics> byStage,int buildRetryAttempts,int recoveredBuildFailures,Double meanBuildRecoveryMs,
                          Long workflowEndToEndMs,long elapsedSinceCreationMs,String rollbackFrequencyStatus) {}
    public record Build(UUID id,UUID generationId,int requirementVersion,int planVersion,String fingerprint,String status,Integer exitCode,Integer tests,Integer failures,Integer errors,Integer skipped) {}
    public record Report(UUID workflowId,String scenario,String status,int requirementVersion,int planVersion,Instant createdAt,Instant completedAt,
                         List<Event> events,List<Build> builds,List<Performance> performanceEvidence,List<VerificationService.View> verificationRuns,List<PrototypeHandoffService.Decision> prototypeHandoffDecisions,List<TaskDraftService.View> taskDraftRuns,Metrics metrics,List<String> remainingGates,boolean releaseAuthorized) {}
    private final WorkflowRunRepository workflows; private final RequirementAnalysisRepository analyses; private final PlanningRepository plans;
    private final PlanApprovalRepository approvals; private final GenerationRepository generations; private final BuildValidationRepository builds;
    private final PerformanceEvidenceRepository evidence; private final VerificationService verification; private final PrototypeHandoffService handoff; private final TaskDraftService drafts;
    public WorkflowEvidenceService(WorkflowRunRepository workflows,RequirementAnalysisRepository analyses,PlanningRepository plans,
            PlanApprovalRepository approvals,GenerationRepository generations,BuildValidationRepository builds,PerformanceEvidenceRepository evidence,VerificationService verification,PrototypeHandoffService handoff,TaskDraftService drafts) {
        this.workflows=workflows;this.analyses=analyses;this.plans=plans;this.approvals=approvals;this.generations=generations;this.builds=builds;this.evidence=evidence;this.verification=verification;this.handoff=handoff;this.drafts=drafts;
    }
    @Transactional
    public Performance submit(UUID workflowId,Submit req) {
        if(req==null || !req.operatorAttests() || req.buildId()==null || req.seededLinks()<1 || req.seededLinks()>10_000_000)
            throw new InvalidRequestException("Explicit operator attestation and bounded seed count required");
        var w=workflows.findWithLockById(workflowId).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));
        var build=builds.findById(req.buildId()).orElseThrow(()->new InvalidStateTransitionException("No matching verified build"));
        if(w.getStatus()!=WorkflowStatus.VALIDATING || !workflowId.equals(build.workflowId) || !"PASSED".equals(build.status)
                || build.requirementVersion!=w.getRequirementVersion() || build.planVersion!=w.getPlanVersion() || !build.fingerprint.equals(req.reviewedFingerprint()))
            throw new InvalidStateTransitionException("Evidence must refer to a successful build of the active plan and exact reviewed fingerprint");
        var result=EvidenceTranscript.parse(req.transcript(),req.scheduledRps(),req.scheduledSeconds());
        String normalized=req.transcript().strip().replace("\r\n","\n"); String digest=hash(normalized);
        var history=evidence.findByWorkflowIdOrderByRecordedAtAsc(workflowId);
        var existing=history.stream().filter(e->e.buildId.equals(build.id) && e.transcriptHash.equals(digest)).findFirst();
        if(existing.isPresent()) {
            var e=existing.get(); if(e.seededLinks!=req.seededLinks() || e.scheduledRps!=req.scheduledRps() || e.scheduledSeconds!=req.scheduledSeconds())throw new InvalidStateTransitionException("Transcript already recorded with different parameters");
            return view(e);
        }
        if(history.size()>=20)throw new InvalidStateTransitionException("Maximum 20 performance evidence records per workflow");
        return view(evidence.save(new PerformanceEvidence(workflowId,build,result,req.seededLinks(),req.scheduledRps(),req.scheduledSeconds(),normalized,digest)));
    }
    @Transactional(readOnly=true)
    public Report report(UUID id) {
        var w=workflows.findById(id).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));
        List<Event> events=new ArrayList<>();
        analyses.findByWorkflowIdOrderByRequirementVersionAsc(id).forEach(a->events.add(event("REQUIREMENT_ANALYSIS",a.getId(),a.getRequirementVersion(),null,a.getStatus().name(),a.getStartedAt(),a.getCompletedAt(),a.getFailureCategory())));
        plans.findByWorkflowIdOrderByPlanVersionAscRequirementVersionAsc(id).forEach(p->{
            events.add(event("ARCHITECTURE_PLANNING",p.getId(),p.getRequirementVersion(),p.getPlanVersion(),p.getStatus().name(),p.getStartedAt(),p.getCompletedAt(),p.getFailureCategory()));
            approvals.findById(p.getId()).ifPresent(a->events.add(event("HUMAN_APPROVAL",a.getPlanningAttemptId(),a.getRequirementVersion(),a.getPlanVersion(),a.getDecision().name(),a.getDecidedAt(),a.getDecidedAt(),null)));
        });
        generations.findByWorkflowIdOrderByStartedAtAsc(id).forEach(g->events.add(event("SOURCE_GENERATION",g.id,g.requirementVersion,g.planVersion,g.status.name(),g.startedAt,g.completedAt,g.failureCategory)));
        var attempts=builds.findByWorkflowIdOrderByStartedAtAsc(id);
        attempts.forEach(b->events.add(event("MAVEN_VALIDATION",b.id,b.requirementVersion,b.planVersion,b.status,b.startedAt,b.completedAt,b.reason)));
        var verificationRuns=verification.history(id);
        verificationRuns.forEach(v->events.add(event("VERIFICATION_DAG",v.id(),v.requirementVersion(),v.planVersion(),v.status(),v.startedAt(),v.completedAt(),null)));
        events.sort(Comparator.comparing(Event::startedAt));
        List<Build> buildViews=attempts.stream().map(b->new Build(b.id,b.generationId,b.requirementVersion,b.planVersion,b.fingerprint,b.status,b.exitCode,b.tests,b.failures,b.errors,b.skipped)).toList();
        return new Report(id,w.getScenarioType().name(),w.getStatus().name(),w.getRequirementVersion(),w.getPlanVersion(),w.getCreatedAt(),w.getCompletedAt(),List.copyOf(events),buildViews,
                evidence.findByWorkflowIdOrderByRecordedAtAsc(id).stream().map(WorkflowEvidenceService::view).toList(),verificationRuns,handoff.history(id),drafts.history(id),metrics(events,attempts,w.getCreatedAt(),w.getCompletedAt()),
                List.of("Task drafting may generate per-task source patches; execution-only tasks and acceptance criteria still require independent validation","Full release authorization remains blocked; limited prototype handoff decisions are recorded separately; comprehensive security assurance remains outstanding","Operator performance evidence is not independently measured by orchestrator","Sustained successful redirect throughput not measured by transcript","Runtime re-planning and rollback remain outstanding; pre-execution source re-planning is available separately"),false);
    }
    static Metrics metrics(List<Event> events,List<BuildValidationAttempt> attempts,Instant created,Instant completed) {
        Map<String,StageMetrics> stages=new LinkedHashMap<>();
        for(Event e:events) {
            if(e.stage().equals("HUMAN_APPROVAL"))continue; // human decisions are not machine execution success rates
            var m=stages.getOrDefault(e.stage(),new StageMetrics(0,0,0,null));
            int success=m.successful(),failed=m.unsuccessful(),running=m.running();
            switch(e.status()){case "SUCCEEDED","GENERATED","PASSED" -> success++;case "RUNNING" -> running++;default -> failed++;}
            stages.put(e.stage(),new StageMetrics(success,failed,running,success+failed==0?null:success/(double)(success+failed)));
        }
        Map<UUID,Instant> firstFailure=new HashMap<>(); Map<UUID,String> previous=new HashMap<>(); int retries=0,recoveries=0;long recoveryMs=0;
        for(var b:attempts) {
            String prior=previous.put(b.generationId,b.status);
            if("FAILED".equals(prior)||"INTERRUPTED".equals(prior))retries++;
            if((b.status.equals("FAILED")||b.status.equals("INTERRUPTED")) && b.completedAt!=null)firstFailure.putIfAbsent(b.generationId,b.completedAt);
            if(b.status.equals("PASSED") && b.completedAt!=null) {
                Instant failedAt=firstFailure.remove(b.generationId);
                if(failedAt!=null){recoveries++;recoveryMs+=elapsed(failedAt,b.completedAt);}
            }
        }
        return new Metrics(Collections.unmodifiableMap(stages),retries,recoveries,recoveries==0?null:recoveryMs/(double)recoveries,
                completed==null?null:elapsed(created,completed),elapsed(created,completed==null?Instant.now():completed),"NOT_MEASURED_REAL_ROLLBACK");
    }
    private static Event event(String stage,UUID id,int rv,Integer pv,String status,Instant start,Instant end,String error){return new Event(stage,id,rv,pv,status,start,end,end==null?null:elapsed(start,end),error);}
    private static long elapsed(Instant start,Instant end){return Math.max(0,Duration.between(start,end).toMillis());}
    private static Performance view(PerformanceEvidence e){return new Performance(e.id,e.buildId,e.fingerprint,e.recordedAt,"OPERATOR_ATTESTED_TRANSCRIPT",e.transcriptHash,e.seededLinks,e.scheduledRps,e.scheduledSeconds,e.requests,e.completed,e.redirects,e.notFound,e.unexpected,e.redirectP95,
            e.seededLinks>=100_000 && e.scheduledRps>=100 && e.scheduledSeconds>=60 && e.completed==e.requests && e.unexpected==0 && e.redirects>0 && e.redirectP95<100.0,false,e.transcript);}
    private static String hash(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
}
