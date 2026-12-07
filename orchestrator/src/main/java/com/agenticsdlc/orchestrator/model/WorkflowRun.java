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
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException;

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

    private static final Map<WorkflowStatus, Set<WorkflowStatus>> ALLOWED_TRANSITIONS = Map.ofEntries(
            Map.entry(WorkflowStatus.CREATED, Set.of(WorkflowStatus.ANALYZING, WorkflowStatus.REJECTED,
                    WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.ANALYZING, Set.of(WorkflowStatus.AWAITING_CLARIFICATION,
                    WorkflowStatus.PLANNING, WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.AWAITING_CLARIFICATION, Set.of(WorkflowStatus.ANALYZING,
                    WorkflowStatus.REJECTED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.PLANNING, Set.of(WorkflowStatus.AWAITING_APPROVAL,
                    WorkflowStatus.RUNNING, WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.AWAITING_APPROVAL, Set.of(WorkflowStatus.RUNNING, WorkflowStatus.REPLANNING,
                    WorkflowStatus.REJECTED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.RUNNING, Set.of(WorkflowStatus.VALIDATING, WorkflowStatus.REPLANNING,
                    WorkflowStatus.ROLLING_BACK, WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.VALIDATING, Set.of(WorkflowStatus.COMPLETED, WorkflowStatus.REPLANNING,
                    WorkflowStatus.ROLLING_BACK, WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.REPLANNING, Set.of(WorkflowStatus.PLANNING, WorkflowStatus.RUNNING,
                    WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.ROLLING_BACK, Set.of(WorkflowStatus.FAILED,
                    WorkflowStatus.SAFE_STOPPED, WorkflowStatus.REJECTED))
    );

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

    public void transitionTo(WorkflowStatus target, Instant timestamp) {
        if (target == null || timestamp == null) {
            throw new IllegalArgumentException("Target status and timestamp are required");
        }
        if (status == target) {
            throw new InvalidStateTransitionException("Workflow is already in state " + target);
        }
        if (!ALLOWED_TRANSITIONS.getOrDefault(status, Set.of()).contains(target)) {
            throw new InvalidStateTransitionException("Workflow transition " + status + " -> " + target + " is not allowed");
        }

        status = target;
        if (startedAt == null && target != WorkflowStatus.CREATED
                && target != WorkflowStatus.REJECTED && target != WorkflowStatus.SAFE_STOPPED) {
            startedAt = timestamp;
        }
        if (target == WorkflowStatus.COMPLETED || target == WorkflowStatus.FAILED
                || target == WorkflowStatus.SAFE_STOPPED || target == WorkflowStatus.REJECTED) {
            completedAt = timestamp;
        } else {
            completedAt = null;
        }
    }

    /** Called only after the service checks failed-plan lineage and operator authorization. */
    public void retryInvalidPlanning(int expectedPlanVersion) {
        if (status != WorkflowStatus.FAILED || scenarioType != ScenarioType.GREENFIELD
                || !"Planning failed: INVALID_RESPONSE".equals(failureReason)
                || planVersion != expectedPlanVersion || planVersion >= 3) {
            throw new InvalidStateTransitionException("Workflow is not eligible for planning retry");
        }
        planVersion++;
        status = WorkflowStatus.PLANNING;
        completedAt = null;
        failureReason = null;
    }

    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
}
