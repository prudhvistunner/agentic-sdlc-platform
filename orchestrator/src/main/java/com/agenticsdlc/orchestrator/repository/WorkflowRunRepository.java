package com.agenticsdlc.orchestrator.repository;

import com.agenticsdlc.orchestrator.model.WorkflowRun;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;
import java.util.List;

public interface WorkflowRunRepository extends JpaRepository<WorkflowRun, UUID> {
    Page<WorkflowRun> findByStatus(WorkflowStatus status, Pageable pageable);
    List<WorkflowRun> findByStatus(WorkflowStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select workflow from WorkflowRun workflow where workflow.id = :id")
    Optional<WorkflowRun> findWithLockById(@Param("id") UUID id);
}
