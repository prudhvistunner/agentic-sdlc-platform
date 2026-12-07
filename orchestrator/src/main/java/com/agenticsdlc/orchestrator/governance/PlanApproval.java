package com.agenticsdlc.orchestrator.governance;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/** Immutable decision for exactly one persisted planning attempt. */
@Entity
@Table(name = "plan_approvals", indexes = @Index(name="idx_approval_workflow", columnList="workflow_id"))
public class PlanApproval {
    public enum Decision { APPROVE, REJECT }
    @Id @Column(name="planning_attempt_id") private UUID planningAttemptId;
    @Version private Long version;
    @Column(name="workflow_id", nullable=false, updatable=false) private UUID workflowId;
    @Column(nullable=false, updatable=false) private int requirementVersion;
    @Column(nullable=false, updatable=false) private int planVersion;
    @Column(nullable=false, updatable=false, length=64) private String fingerprint;
    @Enumerated(EnumType.STRING) @Column(nullable=false, updatable=false, length=16) private Decision decision;
    @Column(nullable=false, updatable=false, length=128) private String operator;
    @Column(nullable=false, updatable=false, length=1000) private String rationale;
    @Column(nullable=false, updatable=false) private Instant decidedAt;
    protected PlanApproval() { }
    PlanApproval(UUID attempt, UUID workflow, int rv, int pv, String fingerprint, Decision decision, String rationale) {
        this.planningAttemptId=attempt; this.workflowId=workflow; this.requirementVersion=rv; this.planVersion=pv;
        this.fingerprint=fingerprint; this.decision=decision; this.operator="local-operator";
        this.rationale=rationale; this.decidedAt=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }
    public UUID getPlanningAttemptId(){return planningAttemptId;}
    public UUID getWorkflowId(){return workflowId;}
    public int getRequirementVersion(){return requirementVersion;}
    public int getPlanVersion(){return planVersion;}
    public String getFingerprint(){return fingerprint;}
    public Decision getDecision(){return decision;}
    public String getOperator(){return operator;}
    public String getRationale(){return rationale;}
    public Instant getDecidedAt(){return decidedAt;}
}
