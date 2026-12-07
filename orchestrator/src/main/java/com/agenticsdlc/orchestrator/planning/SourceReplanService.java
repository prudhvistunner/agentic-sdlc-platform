package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.exception.*;
import com.agenticsdlc.orchestrator.generation.GenerationRepository;
import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.repository.*;
import com.agenticsdlc.orchestrator.workflow.WorkflowLifecycleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

/** Supersedes an unexecuted brownfield plan after an observed source change. */
@Service
public class SourceReplanService {
    static final String CONTEXT_KEY = "planning.source-change";
    static final int MAX_PLAN_VERSION = 3;
    public record Request(UUID planningAttemptId, int requirementVersion, int planVersion, String rationale) {}
    public record Revision(UUID supersededPlanningAttemptId, int requirementVersion, int previousPlanVersion,
                           int newPlanVersion, List<SourceSnapshot.FileIdentity> previousSource,
                           List<SourceSnapshot.FileIdentity> observedSource, List<String> changedPaths,
                           String rationale, String operator, String status) {}
    public record History(int planVersion, String recordedAt, String changeRecord) {}
    private final WorkflowRunRepository workflows;
    private final WorkflowTaskRepository tasks;
    private final PlanningRepository plans;
    private final GenerationRepository generations;
    private final WorkflowContextRepository contexts;
    private final BrownfieldSourceReader sources;
    private final PlanJson json;
    private final WorkflowLifecycleService lifecycle;

    public SourceReplanService(WorkflowRunRepository workflows, WorkflowTaskRepository tasks,
            PlanningRepository plans, GenerationRepository generations, WorkflowContextRepository contexts,
            BrownfieldSourceReader sources, PlanJson json, WorkflowLifecycleService lifecycle) {
        this.workflows=workflows; this.tasks=tasks; this.plans=plans; this.generations=generations;
        this.contexts=contexts; this.sources=sources; this.json=json; this.lifecycle=lifecycle;
    }
    @Transactional
    public Revision revise(UUID id, Request request) {
        if(request==null || request.planningAttemptId()==null || request.rationale()==null
                || request.rationale().isBlank() || request.rationale().length()>1000 || request.rationale().indexOf('\0')>=0)
            throw new InvalidRequestException("Planning attempt and nonblank rationale (maximum 1000 characters) required");
        var w=workflows.findWithLockById(id).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));
        if(w.getScenarioType()!=ScenarioType.BROWNFIELD || w.getStatus()!=WorkflowStatus.AWAITING_APPROVAL)
            throw conflict("Source re-planning requires a brownfield proposal awaiting execution admission");
        int rv=w.getRequirementVersion(), pv=w.getPlanVersion();
        if(rv!=request.requirementVersion() || pv!=request.planVersion())throw conflict("Stale source re-planning request");
        if(pv>=MAX_PLAN_VERSION)throw conflict("Source re-planning budget exhausted; create a new workflow");
        var prior=plans.findByWorkflowIdAndRequirementVersionAndPlanVersion(id,rv,pv)
                .filter(p->p.getStatus()==PlanningAttempt.Status.SUCCEEDED && p.getSourceSnapshotJson()!=null)
                .orElseThrow(()->conflict("No successful source-backed plan"));
        if(!prior.getId().equals(request.planningAttemptId()))throw conflict("Stale planning attempt");
        if(tasks.countByWorkflowRunIdAndPlanVersion(id,pv)!=0 || generations.findByPlanningAttemptId(prior.getId()).isPresent())
            throw conflict("Executed plans cannot be superseded through this endpoint");
        var old=json.readSnapshot(prior.getSourceSnapshotJson()).identities();
        var current=sources.read().identities();
        List<String> changed=changedPaths(old,current);
        if(changed.isEmpty())throw conflict("No selected source changes detected");
        int next=pv+1;
        var revision=new Revision(prior.getId(),rv,pv,next,old,current,changed,request.rationale().strip(),"local-operator","PLANNING");
        // Historical proposal, approval and source snapshot remain immutable. Active version is the admission boundary.
        lifecycle.transition(w,WorkflowStatus.REPLANNING);
        w.setPlanVersion(next);
        contexts.save(new WorkflowContext(id,null,CONTEXT_KEY,json.write(revision),rv,next));
        lifecycle.transition(w,WorkflowStatus.PLANNING);
        return revision;
    }
    @Transactional(readOnly=true)
    public List<History> history(UUID id) {
        if(!workflows.existsById(id))throw new ResourceNotFoundException("Workflow not found");
        return contexts.findByWorkflowRunIdAndContextKeyOrderByPlanVersionAsc(id,CONTEXT_KEY).stream()
                .map(c->new History(c.getPlanVersion(),c.getCreatedAt().toString(),c.getContextValue())).toList();
    }
    static List<String> changedPaths(List<SourceSnapshot.FileIdentity> old,List<SourceSnapshot.FileIdentity> current) {
        Map<String,String> a=new HashMap<>(), b=new HashMap<>();
        old.forEach(f->a.put(f.path(),f.sha256())); current.forEach(f->b.put(f.path(),f.sha256()));
        Set<String> paths=new TreeSet<>(a.keySet()); paths.addAll(b.keySet());
        return paths.stream().filter(p->!Objects.equals(a.get(p),b.get(p))).toList();
    }
    private static InvalidStateTransitionException conflict(String message){return new InvalidStateTransitionException(message);}
}
