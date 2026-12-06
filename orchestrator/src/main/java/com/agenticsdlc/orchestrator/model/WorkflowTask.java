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
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "workflow_tasks", indexes = {
        @Index(name = "idx_task_workflow", columnList = "workflowRunId"),
        @Index(name = "idx_task_workflow_status", columnList = "workflowRunId,status")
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

    public WorkflowTask(UUID workflowRunId, String taskName, String description, TaskType taskType,
                        RiskLevel riskLevel, boolean approvalRequired, int maxRetries, int planVersion) {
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

    public void setStatus(TaskStatus status) { this.status = status; }
    public void setAttemptCount(int attemptCount) { this.attemptCount = attemptCount; }
    public void setInputContext(String inputContext) { this.inputContext = inputContext; }
    public void setOutputContext(String outputContext) { this.outputContext = outputContext; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }

    public void incrementAttemptCount() {
        if (attemptCount >= maxRetries) {
            throw new IllegalArgumentException("Maximum retry count has been reached");
        }
        attemptCount++;
    }
}
