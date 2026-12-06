package com.agenticsdlc.orchestrator.workflow.persist;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class RestartReconciliationRunner implements ApplicationRunner {

    private final RestartReconciliationService reconciliationService;

    public RestartReconciliationRunner(RestartReconciliationService reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @Override
    public void run(ApplicationArguments args) {
        reconciliationService.reconcileInterruptedTasks();
    }
}
