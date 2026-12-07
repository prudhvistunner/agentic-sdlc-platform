package com.agenticsdlc.orchestrator.generation;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name="task_draft_runs",uniqueConstraints=@UniqueConstraint(name="uk_task_draft_plan",columnNames="planning_attempt_id"))
public class TaskDraftRun {
    @Id UUID id;
    @Version Long version;
    @Column(nullable=false,updatable=false) UUID workflowId;
    @Column(name="planning_attempt_id",nullable=false,updatable=false) UUID planningAttemptId;
    @Column(nullable=false,updatable=false) int requirementVersion;
    @Column(nullable=false,updatable=false) int planVersion;
    @Column(nullable=false,updatable=false,length=64) String planFingerprint;
    @Column(nullable=false,length=32) String status;
    @Column(nullable=false,columnDefinition="TEXT") String attemptsJson;
    @Column(nullable=false,updatable=false) Instant startedAt;
    Instant completedAt;
    UUID generationId;
    protected TaskDraftRun() {}
    TaskDraftRun(UUID workflowId,UUID planId,int rv,int pv,String fingerprint) {
        id=UUID.randomUUID();this.workflowId=workflowId;planningAttemptId=planId;requirementVersion=rv;planVersion=pv;
        planFingerprint=fingerprint;status="ACTIVE";attemptsJson="[]";startedAt=Instant.now();
    }
}
