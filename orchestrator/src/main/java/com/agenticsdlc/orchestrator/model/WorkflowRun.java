package com.agenticsdlc.orchestrator.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "workflow_runs", indexes = {
        @Index(name = "idx_workflow_status", columnList = "status"),
        @Index(name = "idx_workflow_created_at", columnList = "createdAt")
})
public class WorkflowRun {

    @Id
    @UuidGenerator
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "original_requirement", nullable = false, columnDefinition = "TEXT")
    private String originalRequirement;

    @Column(name = "normalized_requirement", nullable = false, columnDefinition = "TEXT")
    private String normalizedRequirement;

    @Enumerated(EnumType.STRING)
    @Column(name = "scenario_type", nullable = false, length = 32)
    private ScenarioType scenarioType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private WorkflowStatus status;

    @Column(name = "requirement_version", nullable = false)
    private int requirementVersion;

    @Column(name = "plan_version", nullable = false)
    private int planVersion;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected WorkflowRun() {
    }

    public WorkflowRun(String name, String originalRequirement, String normalizedRequirement,
                       ScenarioType scenarioType) {
        this.name = name;
        this.originalRequirement = originalRequirement;
        this.normalizedRequirement = normalizedRequirement;
        this.scenarioType = scenarioType;
        this.status = WorkflowStatus.CREATED;
        this.requirementVersion = 1;
        this.planVersion = 1;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getOriginalRequirement() { return originalRequirement; }
    public String getNormalizedRequirement() { return normalizedRequirement; }
    public ScenarioType getScenarioType() { return scenarioType; }
    public WorkflowStatus getStatus() { return status; }
    public int getRequirementVersion() { return requirementVersion; }
    public int getPlanVersion() { return planVersion; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public String getFailureReason() { return failureReason; }
    public long getVersion() { return version; }

    public void setName(String name) { this.name = name; }
    public void setNormalizedRequirement(String normalizedRequirement) { this.normalizedRequirement = normalizedRequirement; }
    public void setStatus(WorkflowStatus status) { this.status = status; }
    public void setRequirementVersion(int requirementVersion) { this.requirementVersion = requirementVersion; }
    public void setPlanVersion(int planVersion) { this.planVersion = planVersion; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
}
