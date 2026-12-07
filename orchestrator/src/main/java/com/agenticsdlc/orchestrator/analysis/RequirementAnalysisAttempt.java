package com.agenticsdlc.orchestrator.analysis;

import com.agenticsdlc.orchestrator.model.WorkflowRun;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "requirement_analysis_attempts", uniqueConstraints = @UniqueConstraint(
        name = "uk_analysis_workflow_version", columnNames = {"workflow_id", "requirement_version"}))
public class RequirementAnalysisAttempt {
    public enum Status { RUNNING, SUCCEEDED, FAILED, INTERRUPTED }
    @Id private UUID id;
    @Version private Long version;
    @Column(name = "workflow_id", nullable = false, updatable = false) private UUID workflowId;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workflow_id", insertable = false, updatable = false, nullable = false)
    private WorkflowRun workflow;
    @Column(name = "requirement_version", nullable = false, updatable = false) private int requirementVersion;
    @Column(nullable = false, columnDefinition = "TEXT", updatable = false) private String answersJson;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 24) private Status status;
    @Column(columnDefinition = "TEXT") private String resultJson;
    @Column(length = 128) private String provider;
    private Long durationMs;
    @Column(length = 64) private String failureCategory;
    @Column(nullable = false, updatable = false) private Instant startedAt;
    private Instant completedAt;

    protected RequirementAnalysisAttempt() { }

    public RequirementAnalysisAttempt(UUID id, UUID workflowId, int requirementVersion, String answersJson) {
        this.id = id;
        this.workflowId = workflowId;
        this.requirementVersion = requirementVersion;
        this.answersJson = answersJson;
        this.status = Status.RUNNING;
        this.startedAt = Instant.now();
    }
    void succeed(String resultJson, String provider, long durationMs) {
        requireRunning();
        this.resultJson = resultJson;
        this.provider = provider;
        this.durationMs = durationMs;
        this.status = Status.SUCCEEDED;
        this.completedAt = Instant.now();
    }
    void fail(String category, boolean interrupted) {
        requireRunning();
        this.failureCategory = category;
        this.status = interrupted ? Status.INTERRUPTED : Status.FAILED;
        this.completedAt = Instant.now();
    }
    private void requireRunning() {
        if (status != Status.RUNNING) throw new IllegalStateException("Analysis already finalized");
    }
    public UUID getId() { return id; }
    public UUID getWorkflowId() { return workflowId; }
    public int getRequirementVersion() { return requirementVersion; }
    public String getAnswersJson() { return answersJson; }
    public Status getStatus() { return status; }
    public String getResultJson() { return resultJson; }
    public String getProvider() { return provider; }
    public Long getDurationMs() { return durationMs; }
    public String getFailureCategory() { return failureCategory; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
}
