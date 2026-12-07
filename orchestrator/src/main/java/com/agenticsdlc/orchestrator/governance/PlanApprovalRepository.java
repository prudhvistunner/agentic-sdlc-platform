package com.agenticsdlc.orchestrator.governance;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface PlanApprovalRepository extends JpaRepository<PlanApproval, UUID> { }
