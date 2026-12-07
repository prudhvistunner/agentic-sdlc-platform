package com.agenticsdlc.orchestrator.generation;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="build_validation_attempts")
public class BuildValidationAttempt {
    @Id UUID id;
    @Version Long version;
    @Column(nullable=false,updatable=false) UUID workflowId;
    @Column(nullable=false,updatable=false) UUID generationId;
    @Column(nullable=false,updatable=false) int requirementVersion;
    @Column(nullable=false,updatable=false) int planVersion;
    @Column(nullable=false,updatable=false,length=64) String fingerprint;
    @Column(nullable=false,updatable=false,columnDefinition="TEXT") String snapshotJson;
    @Column(nullable=false,length=24) String status;
    @Column(nullable=false,updatable=false) Instant startedAt;
    Instant completedAt;
    Integer exitCode;
    Integer tests;
    Integer failures;
    Integer errors;
    Integer skipped;
    @Column(length=128) String reason;
    @Column(length=2048) String workspace;
    @Column(columnDefinition="TEXT") String outputTail;
    protected BuildValidationAttempt() {}
    BuildValidationAttempt(UUID workflowId, GenerationAttempt generation, String fingerprint, String snapshotJson) {
        this.id=UUID.randomUUID(); this.workflowId=workflowId; this.generationId=generation.id;
        this.requirementVersion=generation.requirementVersion; this.planVersion=generation.planVersion;
        this.fingerprint=fingerprint; this.snapshotJson=snapshotJson; this.status="RUNNING"; this.startedAt=Instant.now();
    }
}
