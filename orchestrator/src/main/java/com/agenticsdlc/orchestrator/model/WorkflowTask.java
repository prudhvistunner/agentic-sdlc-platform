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
import org.hibernate.annotations.Check;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException;

@Entity
@Check(constraints = "max_retries >= 0 AND max_retries <= 10 AND attempt_count >= 0 AND attempt_count <= max_retries + 1 AND plan_version > 0")
@Table(name = "workflow_tasks", indexes = {
        @Index(name = "idx_task_workflow_plan", columnList = "workflowRunId,planVersion"),
        @Index(name = "idx_task_active_status", columnList = "workflowRunId,planVersion,status")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_workflow_task_name", columnNames = {"workflowRunId", "taskName", "planVersion"})
})
public class WorkflowTask {

    @Id
    @UuidGenerator
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "workflowRunId", nullable = false)
    private UUID workflowRunId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workflowRunId", nullable = false, insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_task_workflow"))
    private WorkflowRun workflowRun;

    @Column(name = "taskName", nullable = false, length = 255)
    private String taskName;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "taskType", nullable = false, length = 32)
    private TaskType taskType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private TaskStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "riskLevel", nullable = false, length = 32)
    private RiskLevel riskLevel;

    @Column(name = "approvalRequired", nullable = false)
    private boolean approvalRequired;

    @Column(name = "attemptCount", nullable = false)
    private int attemptCount;

    @Column(name = "maxRetries", nullable = false)
    private int maxRetries;

    @Column(name = "planVersion", nullable = false)
    private int planVersion;

    @Column(name = "inputContext", columnDefinition = "TEXT")
    private String inputContext;

    @Column(name = "outputContext", columnDefinition = "TEXT")
    private String outputContext;

    @Column(name = "failureReason", columnDefinition = "TEXT")
    private String failureReason;

    @Column(name = "createdAt", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updatedAt", nullable = false)
    private Instant updatedAt;

    @Column(name = "startedAt")
    private Instant startedAt;

    @Column(name = "completedAt")
    private Instant completedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected WorkflowTask() {
    }

    public static final int MAX_ADDITIONAL_RETRIES = 10;

    private static final Map<TaskStatus, Set<TaskStatus>> ALLOWED_TRANSITIONS = Map.ofEntries(
            Map.entry(TaskStatus.PENDING, Set.of(TaskStatus.READY, TaskStatus.AWAITING_APPROVAL,
                    TaskStatus.BLOCKED, TaskStatus.INVALIDATED, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.READY, Set.of(TaskStatus.AWAITING_APPROVAL, TaskStatus.RUNNING,
                    TaskStatus.BLOCKED, TaskStatus.INVALIDATED, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.AWAITING_APPROVAL, Set.of(TaskStatus.READY, TaskStatus.RUNNING,
                    TaskStatus.BLOCKED, TaskStatus.INVALIDATED, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.RUNNING, Set.of(TaskStatus.SUCCEEDED, TaskStatus.FAILED,
                    TaskStatus.BLOCKED, TaskStatus.INVALIDATED)),
            Map.entry(TaskStatus.SUCCEEDED, Set.of(TaskStatus.INVALIDATED, TaskStatus.ROLLED_BACK)),
            Map.entry(TaskStatus.FAILED, Set.of(TaskStatus.RETRY_PENDING, TaskStatus.BLOCKED,
                    TaskStatus.INVALIDATED, TaskStatus.ROLLED_BACK, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.RETRY_PENDING, Set.of(TaskStatus.READY, TaskStatus.RUNNING,
                    TaskStatus.BLOCKED, TaskStatus.INVALIDATED)),
            Map.entry(TaskStatus.BLOCKED, Set.of(TaskStatus.READY, TaskStatus.INVALIDATED,
                    TaskStatus.ROLLED_BACK, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.INVALIDATED, Set.of(TaskStatus.RETRY_PENDING, TaskStatus.READY,
                    TaskStatus.BLOCKED, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.ROLLED_BACK, Set.of(TaskStatus.RETRY_PENDING, TaskStatus.BLOCKED,
                    TaskStatus.INVALIDATED, TaskStatus.SKIPPED))
    );

    public WorkflowTask(UUID id, UUID workflowRunId, String taskName, String description, TaskType taskType,
                        RiskLevel riskLevel, boolean approvalRequired, int maxRetries, int planVersion) {
        this(workflowRunId, taskName, description, taskType, riskLevel,
                approvalRequired, maxRetries, planVersion);
        if (id == null) throw new IllegalArgumentException("Task identifier is required");
        this.id = id;
    }

    public WorkflowTask(UUID workflowRunId, String taskName, String description, TaskType taskType,
                        RiskLevel riskLevel, boolean approvalRequired, int maxRetries, int planVersion) {
        if (workflowRunId == null) throw new IllegalArgumentException("Workflow identifier is required");
        if (taskName == null || taskName.isBlank()) throw new IllegalArgumentException("Task name is required");
        if (taskName.length() > 255) throw new IllegalArgumentException("Task name must not exceed 255 characters");
        if (taskType == null || riskLevel == null) throw new IllegalArgumentException("Task type and risk level are required");
        if (maxRetries < 0) throw new IllegalArgumentException("Maximum retries cannot be negative");
        if (maxRetries > MAX_ADDITIONAL_RETRIES) {
            throw new IllegalArgumentException("Maximum retries cannot exceed " + MAX_ADDITIONAL_RETRIES);
        }
        if (planVersion <= 0) throw new IllegalArgumentException("Plan version must be positive");
        this.workflowRunId = workflowRunId;
        this.taskName = taskName;
        this.description = description;
        this.taskType = taskType;
        this.status = TaskStatus.PENDING;
        this.riskLevel = riskLevel;
        this.approvalRequired = approvalRequired;
        this.attemptCount = 0;
        this.maxRetries = maxRetries;
        this.planVersion = planVersion;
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
    public UUID getWorkflowRunId() { return workflowRunId; }
    public String getTaskName() { return taskName; }
    public String getDescription() { return description; }
    public TaskType getTaskType() { return taskType; }
    public TaskStatus getStatus() { return status; }
    public RiskLevel getRiskLevel() { return riskLevel; }
    public boolean isApprovalRequired() { return approvalRequired; }
    public int getAttemptCount() { return attemptCount; }
    public int getMaxRetries() { return maxRetries; }
    public int getPlanVersion() { return planVersion; }
    public String getInputContext() { return inputContext; }
    public String getOutputContext() { return outputContext; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public long getVersion() { return version; }

    public void setInputContext(String inputContext) { this.inputContext = inputContext; }
    public void setOutputContext(String outputContext) { this.outputContext = outputContext; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }

    public void transitionTo(TaskStatus target, Instant timestamp) {
        if (target == null || timestamp == null) {
            throw new IllegalArgumentException("Target status and timestamp are required");
        }
        if (status == target) {
            throw new InvalidStateTransitionException("Task is already in state " + target);
        }
        if (!ALLOWED_TRANSITIONS.getOrDefault(status, Set.of()).contains(target)) {
            throw new InvalidStateTransitionException("Task transition " + status + " -> " + target + " is not allowed");
        }

        if (target == TaskStatus.RUNNING) {
            recordAttempt(timestamp);
        }

        status = target;
        if (target == TaskStatus.SUCCEEDED || target == TaskStatus.FAILED
                || target == TaskStatus.INVALIDATED || target == TaskStatus.ROLLED_BACK
                || target == TaskStatus.SKIPPED) {
            completedAt = timestamp;
        } else {
            completedAt = null;
        }
    }

    private void recordAttempt(Instant timestamp) {
        int totalAllowedAttempts = maxRetries + 1;
        if (attemptCount >= totalAllowedAttempts) {
            throw new IllegalArgumentException("Maximum attempt count has been reached");
        }
        attemptCount++;
        if (startedAt == null) {
            startedAt = timestamp;
        }
    }
}
