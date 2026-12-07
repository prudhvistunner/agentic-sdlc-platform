package com.agenticsdlc.orchestrator.governance;

import com.agenticsdlc.orchestrator.exception.*;
import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.planning.*;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.agenticsdlc.orchestrator.workflow.WorkflowLifecycleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

@Service
public class PlanApprovalService {
    private final WorkflowRunRepository workflows;
    private final PlanningRepository planning;
    private final PlanApprovalRepository approvals;
    private final PlanJson json;
    private final BrownfieldSourceReader sources;
    private final WorkflowLifecycleService lifecycle;
    public PlanApprovalService(WorkflowRunRepository workflows, PlanningRepository planning, PlanApprovalRepository approvals,
            PlanJson json, BrownfieldSourceReader sources, WorkflowLifecycleService lifecycle) {
        this.workflows=workflows; this.planning=planning; this.approvals=approvals; this.json=json;
        this.sources=sources; this.lifecycle=lifecycle;
    }
    @Transactional(readOnly=true)
    public ApprovalReview review(UUID id) {
        WorkflowRun w=workflows.findById(id).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));
        PlanningAttempt p=activePlan(w);
        return view(w,p,approvals.findById(p.getId()).orElse(null));
    }
    @Transactional
    public ApprovalReview decide(UUID id, ApprovalRequest request) {
        WorkflowRun w=lock(id);
        if(w.getStatus()!=WorkflowStatus.AWAITING_APPROVAL) throw conflict("Workflow is not awaiting approval");
        PlanningAttempt p=activePlan(w);
        if(!p.getId().equals(request.planningAttemptId()) || w.getRequirementVersion()!=request.requirementVersion()
                || w.getPlanVersion()!=request.planVersion() || !fingerprint(p).equals(request.fingerprint()))
            throw conflict("Approval references a stale or different proposal");
        if(approvals.existsById(p.getId())) throw conflict("A decision already exists for this plan");
        if(request.decision()==null || request.rationale()==null || request.rationale().isBlank() || request.rationale().length()>1000)
            throw new InvalidRequestException("Decision and rationale are required");
        if(request.decision()==PlanApproval.Decision.APPROVE) checkSource(w,p);
        PlanApproval a=approvals.save(new PlanApproval(p.getId(),id,w.getRequirementVersion(),w.getPlanVersion(),
                fingerprint(p),request.decision(),request.rationale().strip()));
        if(a.getDecision()==PlanApproval.Decision.REJECT) lifecycle.transition(w,WorkflowStatus.REJECTED);
        return view(w,p,a);
    }
    /** Future executor must call in its admission transaction; this method does not execute tasks. */
    @Transactional(propagation=Propagation.MANDATORY)
    public PlanningAttempt requireApproved(UUID id) {
        WorkflowRun w=lock(id);
        if(w.getStatus()!=WorkflowStatus.AWAITING_APPROVAL) throw conflict("Plan is not at the execution admission boundary");
        PlanningAttempt p=activePlan(w);
        PlanApproval a=approvals.findById(p.getId()).orElseThrow(()->conflict("Human approval is required"));
        if(a.getDecision()!=PlanApproval.Decision.APPROVE || !a.getWorkflowId().equals(id)
                || a.getRequirementVersion()!=w.getRequirementVersion() || a.getPlanVersion()!=w.getPlanVersion()
                || !fingerprint(p).equals(a.getFingerprint())) throw conflict("No valid approval for the active plan");
        checkSource(w,p);
        return p;
    }
    private void checkSource(WorkflowRun w, PlanningAttempt p) {
        if(w.getScenarioType()!=ScenarioType.BROWNFIELD) return;
        if(p.getSourceSnapshotJson()==null) throw conflict("Brownfield source evidence is missing");
        var old=json.readSnapshot(p.getSourceSnapshotJson()).identities();
        var current=sources.read().identities();
        if(!old.equals(current)) throw conflict("Brownfield source changed since planning; a new plan is required");
    }
    private PlanningAttempt activePlan(WorkflowRun w) {
        return planning.findByWorkflowIdAndRequirementVersionAndPlanVersion(w.getId(),w.getRequirementVersion(),w.getPlanVersion())
            .filter(p->p.getStatus()==PlanningAttempt.Status.SUCCEEDED && p.getProposalJson()!=null)
            .orElseThrow(()->conflict("No successful proposal for the active versions"));
    }
    private ApprovalReview view(WorkflowRun w, PlanningAttempt p, PlanApproval a) {
        var permissions=json.readStored(p.getProposalJson()).tasks().stream().map(t->new ApprovalReview.TaskPermission(
                t.id(),t.type().name(),t.risk().name(),true,t.type()==TaskType.RELEASE_READINESS)).toList();
        return new ApprovalReview(w.getId(),w.getStatus(),p.getId(),p.getRequirementVersion(),p.getPlanVersion(),fingerprint(p),
                a==null?"PENDING":a.getDecision()==PlanApproval.Decision.APPROVE?"APPROVED":"REJECTED", permissions,false,
                a==null?null:new ApprovalReview.DecisionRecord(a.getDecision(),a.getOperator(),a.getRationale(),a.getDecidedAt()));
    }
    static String fingerprint(PlanningAttempt p) {
        try {
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            for(String s: new String[]{p.getId().toString(),p.getWorkflowId().toString(),p.getSourceAnalysisId().toString(),
                    Integer.toString(p.getRequirementVersion()),Integer.toString(p.getPlanVersion()),p.getProposalJson(),p.getSourceSnapshotJson()}) {
                if(s==null){d.update(ByteBuffer.allocate(4).putInt(-1).array());continue;}
                byte[] bytes=s.getBytes(StandardCharsets.UTF_8);
                d.update(ByteBuffer.allocate(4).putInt(bytes.length).array()); d.update(bytes);
            }
            return HexFormat.of().formatHex(d.digest());
        } catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    private WorkflowRun lock(UUID id){return workflows.findWithLockById(id).orElseThrow(()->new ResourceNotFoundException("Workflow not found"));}
    private static InvalidStateTransitionException conflict(String message){return new InvalidStateTransitionException(message);}
}
