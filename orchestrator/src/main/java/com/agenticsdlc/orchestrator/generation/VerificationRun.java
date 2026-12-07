package com.agenticsdlc.orchestrator.generation;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="verification_runs",indexes=@Index(name="idx_verification_workflow",columnList="workflow_id"))
public class VerificationRun {
    @Id UUID id;
    @Version Long version;
    @Column(name="workflow_id",nullable=false,updatable=false) UUID workflowId;
    @Column(nullable=false,updatable=false) UUID buildId;
    @Column(nullable=false,updatable=false) int requirementVersion;
    @Column(nullable=false,updatable=false) int planVersion;
    @Column(nullable=false,updatable=false,length=64) String fingerprint;
    @Column(nullable=false,updatable=false,length=64) String probeHash;
    @Column(nullable=false,updatable=false) Instant startedAt;
    Instant completedAt;
    @Column(nullable=false,length=24) String status;
    @Column(nullable=false,columnDefinition="TEXT") String nodesJson;
    protected VerificationRun() {}
    VerificationRun(BuildValidationAttempt build,String probeHash,String nodesJson) {
        this.id=UUID.randomUUID();this.workflowId=build.workflowId;this.buildId=build.id;
        this.requirementVersion=build.requirementVersion;this.planVersion=build.planVersion;
        this.fingerprint=build.fingerprint;this.probeHash=probeHash;this.nodesJson=nodesJson;
        this.startedAt=Instant.now();this.status="RUNNING";
    }
}
