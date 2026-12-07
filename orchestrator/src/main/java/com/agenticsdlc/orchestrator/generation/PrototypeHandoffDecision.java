package com.agenticsdlc.orchestrator.generation;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="prototype_handoff_decisions",uniqueConstraints=@UniqueConstraint(name="uk_handoff_plan",columnNames={"workflow_id","requirement_version","plan_version"}))
public class PrototypeHandoffDecision {
    @Id UUID id;
    @Version Long version;
    @Column(name="workflow_id",nullable=false,updatable=false) UUID workflowId;
    @Column(name="requirement_version",nullable=false,updatable=false) int requirementVersion;
    @Column(name="plan_version",nullable=false,updatable=false) int planVersion;
    @Column(nullable=false,updatable=false) UUID buildId;
    @Column(nullable=false,updatable=false) UUID verificationId;
    @Column(nullable=false,updatable=false,length=64) String fingerprint;
    @Column(nullable=false,updatable=false,length=64) String reviewDigest;
    @Column(nullable=false,updatable=false,length=16) String decision;
    @Column(nullable=false,updatable=false,length=1000) String rationale;
    @Column(nullable=false,updatable=false) Instant decidedAt;
    protected PrototypeHandoffDecision() {}
    PrototypeHandoffDecision(PrototypeHandoffService.Review review,PrototypeHandoffService.Request request) {
        id=UUID.randomUUID();workflowId=review.workflowId();requirementVersion=review.requirementVersion();planVersion=review.planVersion();
        buildId=review.buildId();verificationId=review.verificationId();fingerprint=review.fingerprint();reviewDigest=review.reviewDigest();
        decision=request.decision();rationale=request.rationale().strip();decidedAt=Instant.now();
    }
}
