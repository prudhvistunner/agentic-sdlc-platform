package com.agenticsdlc.orchestrator.generation;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="performance_evidence", indexes=@Index(name="idx_perf_workflow", columnList="workflow_id"))
public class PerformanceEvidence {
    @Id UUID id;
    @Version Long version;
    @Column(name="workflow_id", nullable=false, updatable=false) UUID workflowId;
    @Column(nullable=false, updatable=false) UUID buildId;
    @Column(nullable=false, updatable=false, length=64) String fingerprint;
    @Column(nullable=false, updatable=false) Instant recordedAt;
    @Column(nullable=false, updatable=false, length=4000) String transcript;
    @Column(nullable=false, updatable=false, length=64) String transcriptHash;
    @Column(nullable=false, updatable=false) int seededLinks;
    @Column(nullable=false, updatable=false) int scheduledRps;
    @Column(nullable=false, updatable=false) int scheduledSeconds;
    @Column(nullable=false, updatable=false) int requests;
    @Column(nullable=false, updatable=false) int completed;
    @Column(nullable=false, updatable=false) int redirects;
    @Column(nullable=false, updatable=false) int notFound;
    @Column(nullable=false, updatable=false) int unexpected;
    @Column(nullable=false, updatable=false) double redirectP95;
    protected PerformanceEvidence() {}
    PerformanceEvidence(UUID workflowId, BuildValidationAttempt build, EvidenceTranscript.Result r,
                        int links,int rps,int seconds,String transcript,String hash) {
        this.id=UUID.randomUUID(); this.workflowId=workflowId; this.buildId=build.id;
        this.fingerprint=build.fingerprint; this.recordedAt=Instant.now(); this.transcript=transcript;
        this.transcriptHash=hash; this.seededLinks=links; this.scheduledRps=rps; this.scheduledSeconds=seconds;
        this.requests=r.requests(); this.completed=r.completed(); this.redirects=r.redirects();
        this.notFound=r.notFound(); this.unexpected=r.unexpected(); this.redirectP95=r.redirectP95();
    }
}
