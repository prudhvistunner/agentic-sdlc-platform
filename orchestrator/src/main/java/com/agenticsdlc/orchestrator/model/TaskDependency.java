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
@Check(constraints = "plan_version > 0")
@Table(name = "task_dependencies", indexes = {
        @Index(name = "idx_dependency_workflow_plan", columnList = "workflowRunId,planVersion"),
        @Index(name = "idx_dependency_task_plan", columnList = "taskId,planVersion")
}, uniqueConstraints = {
        @UniqueConstraint(name = "uk_task_dependency", columnNames = {"workflowRunId", "taskId", "dependsOnTaskId", "planVersion"})
})
public class TaskDependency {

    @Id
    @UuidGenerator
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "workflowRunId", nullable = false)
    private UUID workflowRunId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workflowRunId", nullable = false, insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_dependency_workflow"))
    private WorkflowRun workflowRun;

    @Column(name = "taskId", nullable = false)
    private UUID taskId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "taskId", nullable = false, insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_dependency_task"))
    private WorkflowTask task;

    @Column(name = "dependsOnTaskId", nullable = false)
    private UUID dependsOnTaskId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "dependsOnTaskId", nullable = false, insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_dependency_depends_on_task"))
    private WorkflowTask dependsOnTask;

    @Column(name = "planVersion", nullable = false)
    private int planVersion;

    @Column(name = "createdAt", nullable = false, updatable = false)
    private Instant createdAt;

    protected TaskDependency() {
    }

    public TaskDependency(UUID workflowRunId, UUID taskId, UUID dependsOnTaskId, int planVersion) {
        if (workflowRunId == null || taskId == null || dependsOnTaskId == null) {
            throw new IllegalArgumentException("Workflow and task identifiers are required");
        }
        if (taskId.equals(dependsOnTaskId)) {
            throw new IllegalArgumentException("A task cannot depend on itself");
        }
        this.workflowRunId = workflowRunId;
        this.taskId = taskId;
        this.dependsOnTaskId = dependsOnTaskId;
        if (planVersion <= 0) throw new IllegalArgumentException("Plan version must be positive");
        this.planVersion = planVersion;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getWorkflowRunId() { return workflowRunId; }
    public UUID getTaskId() { return taskId; }
    public UUID getDependsOnTaskId() { return dependsOnTaskId; }
    public int getPlanVersion() { return planVersion; }
    public Instant getCreatedAt() { return createdAt; }
}
