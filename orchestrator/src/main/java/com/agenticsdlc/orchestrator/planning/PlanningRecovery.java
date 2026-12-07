package com.agenticsdlc.orchestrator.planning;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ApplicationArguments;
import org.springframework.stereotype.Component;

@Component
public class PlanningRecovery implements ApplicationRunner {
    private final PlanningRepository repository;
    private final PlanningState state;
    public PlanningRecovery(PlanningRepository repository, PlanningState state) {
        this.repository = repository;
        this.state = state;
    }
    @Override public void run(ApplicationArguments args) {
        for (var attempt : repository.findByStatus(PlanningAttempt.Status.RUNNING))
            state.reconcile(attempt.getId(), attempt.getWorkflowId());
    }
}
