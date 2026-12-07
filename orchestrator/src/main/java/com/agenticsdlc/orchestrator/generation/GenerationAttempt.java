package com.agenticsdlc.orchestrator.generation;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="generation_attempts", uniqueConstraints=@UniqueConstraint(name="uk_generation_plan",columnNames="planning_attempt_id"))
public class GenerationAttempt {
    public enum Status { RUNNING, GENERATED, FAILED, INTERRUPTED }
    @Id UUID id;
    @Version Long version;
    @Column(name="workflow_id",nullable=false,updatable=false) UUID workflowId;
    @Column(name="planning_attempt_id",nullable=false,updatable=false) UUID planningAttemptId;
    @Column(nullable=false,updatable=false) int requirementVersion;
    @Column(nullable=false,updatable=false) int planVersion;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=24) Status status;
    @Column(columnDefinition="TEXT") String artifactJson;
    @Column(length=128) String provider;
    Long durationMs;
    @Column(length=64) String failureCategory;
    @Column(nullable=false,updatable=false) Instant startedAt;
    Instant completedAt;
    public UUID getId(){return id;}
    public UUID getWorkflowId(){return workflowId;}
    protected GenerationAttempt() { }
    GenerationAttempt(UUID id, UUID workflowId, UUID planId, int rv, int pv) {
        this.id=id; this.workflowId=workflowId; this.planningAttemptId=planId;
        this.requirementVersion=rv; this.planVersion=pv; this.status=Status.RUNNING; this.startedAt=Instant.now();
    }
    void generated(String json,String provider,long duration) {
        this.artifactJson=json; this.provider=provider; this.durationMs=duration;
        this.status=Status.GENERATED; this.completedAt=Instant.now();
    }
    void fail(String category,boolean interrupted) {
        this.failureCategory=category; this.status=interrupted?Status.INTERRUPTED:Status.FAILED; this.completedAt=Instant.now();
    }
}
