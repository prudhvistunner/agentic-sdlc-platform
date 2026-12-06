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
import org.hibernate.annotations.Check;

import java.time.Instant;
import java.util.UUID;

@Entity
@Check(constraints = "requirement_version > 0 AND plan_version > 0")
@Table(name = "workflow_runs", indexes = {
        @Index(name = "idx_workflow_status_created", columnList = "status,createdAt"),
        @Index(name = "idx_workflow_created_id", columnList = "createdAt,id")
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
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Workflow name is required");
        if (originalRequirement == null || originalRequirement.isBlank()) throw new IllegalArgumentException("Original requirement is required");
        if (normalizedRequirement == null || normalizedRequirement.isBlank()) throw new IllegalArgumentException("Normalized requirement is required");
        if (scenarioType == null) throw new IllegalArgumentException("Scenario type is required");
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
    public void setRequirementVersion(int requirementVersion) {
        if (requirementVersion <= 0) throw new IllegalArgumentException("Requirement version must be positive");
        this.requirementVersion = requirementVersion;
    }

    public void setPlanVersion(int planVersion) {
        if (planVersion <= 0) throw new IllegalArgumentException("Plan version must be positive");
        this.planVersion = planVersion;
    }

    public void applyLifecycleStatus(WorkflowStatus status, Instant timestamp) {
        if (status == null || timestamp == null) throw new IllegalArgumentException("Status and timestamp are required");
        this.status = status;
        if (this.startedAt == null && status != WorkflowStatus.CREATED
                && status != WorkflowStatus.REJECTED && status != WorkflowStatus.SAFE_STOPPED) {
            this.startedAt = timestamp;
        }
        if (status == WorkflowStatus.COMPLETED || status == WorkflowStatus.FAILED
                || status == WorkflowStatus.SAFE_STOPPED || status == WorkflowStatus.REJECTED) {
            this.completedAt = timestamp;
        } else {
            this.completedAt = null;
        }
    }

    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
}
