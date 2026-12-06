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
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.annotations.Check;

import java.time.Instant;
import java.util.UUID;

@Entity
@Check(constraints = "plan_version > 0")
@Table(name = "architecture_decisions", indexes = {
        @Index(name = "idx_decision_workflow_plan", columnList = "workflowRunId,planVersion")
})
public class ArchitectureDecision {

    @Id
    @UuidGenerator
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "workflowRunId", nullable = false)
    private UUID workflowRunId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "workflowRunId", nullable = false, insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_decision_workflow"))
    private WorkflowRun workflowRun;

    @Column(name = "sourceTaskId")
    private UUID sourceTaskId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sourceTaskId", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_decision_source_task"))
    private WorkflowTask sourceTask;

    @Column(name = "decisionTitle", nullable = false, length = 255)
    private String decisionTitle;

    @Column(name = "decisionDescription", nullable = false, columnDefinition = "TEXT")
    private String decisionDescription;

    @Column(name = "rationale", nullable = false, columnDefinition = "TEXT")
    private String rationale;

    @Column(name = "alternativesConsidered", columnDefinition = "TEXT")
    private String alternativesConsidered;

    @Column(name = "decisionStatus", nullable = false, length = 32)
    private String decisionStatus;

    @Column(name = "supersedesDecisionId")
    private UUID supersedesDecisionId;

    @Column(name = "planVersion", nullable = false)
    private int planVersion;

    @Column(name = "createdAt", nullable = false, updatable = false)
    private Instant createdAt;

    protected ArchitectureDecision() {
    }

    public ArchitectureDecision(UUID workflowRunId, UUID sourceTaskId, String decisionTitle,
                                String decisionDescription, String rationale, String alternativesConsidered,
                                String decisionStatus, UUID supersedesDecisionId, int planVersion) {
        if (workflowRunId == null) throw new IllegalArgumentException("Workflow identifier is required");
        if (decisionTitle == null || decisionTitle.isBlank()) throw new IllegalArgumentException("Decision title is required");
        if (decisionDescription == null || decisionDescription.isBlank()) throw new IllegalArgumentException("Decision description is required");
        if (rationale == null || rationale.isBlank()) throw new IllegalArgumentException("Decision rationale is required");
        if (decisionStatus == null || decisionStatus.isBlank()) throw new IllegalArgumentException("Decision status is required");
        if (planVersion <= 0) throw new IllegalArgumentException("Plan version must be positive");
        this.workflowRunId = workflowRunId;
        this.sourceTaskId = sourceTaskId;
        this.decisionTitle = decisionTitle;
        this.decisionDescription = decisionDescription;
        this.rationale = rationale;
        this.alternativesConsidered = alternativesConsidered;
        this.decisionStatus = decisionStatus;
        this.supersedesDecisionId = supersedesDecisionId;
        this.planVersion = planVersion;
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getWorkflowRunId() { return workflowRunId; }
    public UUID getSourceTaskId() { return sourceTaskId; }
    public String getDecisionTitle() { return decisionTitle; }
    public String getDecisionDescription() { return decisionDescription; }
    public String getRationale() { return rationale; }
    public String getAlternativesConsidered() { return alternativesConsidered; }
    public String getDecisionStatus() { return decisionStatus; }
    public UUID getSupersedesDecisionId() { return supersedesDecisionId; }
    public int getPlanVersion() { return planVersion; }
    public Instant getCreatedAt() { return createdAt; }
}
