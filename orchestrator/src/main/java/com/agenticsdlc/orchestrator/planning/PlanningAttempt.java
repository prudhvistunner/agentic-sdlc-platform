package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.model.WorkflowRun;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "planning_attempts", uniqueConstraints = @UniqueConstraint(name = "uk_planning_version",
        columnNames = {"workflow_id", "requirement_version", "plan_version"}))
public class PlanningAttempt {
    public enum Status { RUNNING, SUCCEEDED, FAILED, INTERRUPTED }
    @Id private UUID id;
    @Version private Long version;
    @Column(name = "workflow_id", nullable = false, updatable = false) private UUID workflowId;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workflow_id", insertable = false, updatable = false, nullable = false)
    private WorkflowRun workflow;
    @Column(name = "requirement_version", nullable = false, updatable = false) private int requirementVersion;
    @Column(name = "plan_version", nullable = false, updatable = false) private int planVersion;
    @Column(nullable = false, updatable = false) private UUID sourceAnalysisId;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) private Status status;
    @Column(columnDefinition = "TEXT") private String proposalJson;
    @Column(columnDefinition = "TEXT", updatable = false) private String sourceSnapshotJson;
    @Column(length = 128) private String provider;
    private Long durationMs;
    @Column(length = 64) private String failureCategory;
    @Column(length = 80) private String diagnosticCode;
    @Column(nullable = false, updatable = false) private Instant startedAt;
    private Instant completedAt;

    protected PlanningAttempt() { }
    PlanningAttempt(UUID id, UUID workflowId, int requirementVersion, int planVersion, UUID sourceAnalysisId, String sourceSnapshotJson) {
        this.id = id;
        this.workflowId = workflowId;
        this.requirementVersion = requirementVersion;
        this.planVersion = planVersion;
        this.sourceAnalysisId = sourceAnalysisId;
        this.sourceSnapshotJson = sourceSnapshotJson;
        this.status = Status.RUNNING;
        this.startedAt = Instant.now();
    }
    void succeed(String proposal, String provider, long duration) {
        requireRunning();
        this.proposalJson = proposal;
        this.provider = provider;
        this.durationMs = duration;
        this.status = Status.SUCCEEDED;
        this.completedAt = Instant.now();
    }
    void fail(String category, boolean interrupted) {
        fail(category, interrupted, null);
    }
    void fail(String category, boolean interrupted, String diagnosticCode) {
        requireRunning();
        this.diagnosticCode = diagnosticCode;
        this.status = interrupted ? Status.INTERRUPTED : Status.FAILED;
        this.failureCategory = category;
        this.completedAt = Instant.now();
    }
    private void requireRunning() {
        if (status != Status.RUNNING) throw new IllegalStateException("Planning attempt already finalized");
    }
    public UUID getId() { return id; }
    public UUID getWorkflowId() { return workflowId; }
    public int getRequirementVersion() { return requirementVersion; }
    public int getPlanVersion() { return planVersion; }
    public UUID getSourceAnalysisId() { return sourceAnalysisId; }
    public Status getStatus() { return status; }
    public String getSourceSnapshotJson() { return sourceSnapshotJson; }
    public String getProposalJson() { return proposalJson; }
    public String getProvider() { return provider; }
    public Long getDurationMs() { return durationMs; }
    public String getDiagnosticCode() { return diagnosticCode; }
    public String getFailureCategory() { return failureCategory; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
}
