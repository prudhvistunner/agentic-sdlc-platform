package com.agenticsdlc.orchestrator.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.UuidGenerator;

import java.time.Instant;
import java.util.UUID;

@Entity
@Check(constraints = "context_version > 0 AND plan_version > 0")
@Table(name = "workflow_context", indexes = {
        @Index(name = "idx_context_lookup", columnList = "workflowRunId,contextKey,contextVersion"),
        @Index(name = "idx_context_workflow_plan", columnList = "workflowRunId,planVersion")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_context_version", columnNames = {"workflowRunId", "contextKey", "contextVersion", "planVersion"})
})
public class WorkflowContext {

    @Id
    @UuidGenerator
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "workflowRunId", nullable = false)
    private UUID workflowRunId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workflowRunId", nullable = false, insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_context_workflow"))
    private WorkflowRun workflowRun;

    @Column(name = "sourceTaskId")
    private UUID sourceTaskId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sourceTaskId", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_context_source_task"))
    private WorkflowTask sourceTask;

    @Column(name = "contextKey", nullable = false, length = 255)
    private String contextKey;

    @Column(name = "contextValue", nullable = false, columnDefinition = "TEXT")
    private String contextValue;

    @Column(name = "contextVersion", nullable = false)
    private int contextVersion;

    @Column(name = "planVersion", nullable = false)
    private int planVersion;

    @Column(name = "createdAt", nullable = false, updatable = false)
    private Instant createdAt;

    protected WorkflowContext() {
    }

    public WorkflowContext(UUID workflowRunId, UUID sourceTaskId, String contextKey,
                           String contextValue, int contextVersion, int planVersion) {
        if (workflowRunId == null) throw new IllegalArgumentException("Workflow identifier is required");
        if (contextKey == null || contextKey.isBlank()) throw new IllegalArgumentException("Context key is required");
        if (contextValue == null) throw new IllegalArgumentException("Context value is required");
        if (contextVersion <= 0) throw new IllegalArgumentException("Context version must be positive");
        if (planVersion <= 0) throw new IllegalArgumentException("Plan version must be positive");
        this.workflowRunId = workflowRunId;
        this.sourceTaskId = sourceTaskId;
        this.contextKey = contextKey;
        this.contextValue = contextValue;
        this.contextVersion = contextVersion;
        this.planVersion = planVersion;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getWorkflowRunId() { return workflowRunId; }
    public UUID getSourceTaskId() { return sourceTaskId; }
    public String getContextKey() { return contextKey; }
    public String getContextValue() { return contextValue; }
    public int getContextVersion() { return contextVersion; }
    public int getPlanVersion() { return planVersion; }
    public Instant getCreatedAt() { return createdAt; }
}
