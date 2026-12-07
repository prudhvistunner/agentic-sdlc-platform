package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.ai.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
public class PlanningService {
    private final AiProvider provider;
    private final PlanJson json;
    private final PlanningState state;
    public PlanningService(AiProvider provider, PlanJson json, PlanningState state) {
        this.provider = provider;
        this.json = json;
        this.state = state;
    }
    @Transactional(propagation = Propagation.NEVER)
    public PlanningResponse generate(UUID id) {
        var claim = state.claim(id);
        try {
            var response = provider.execute(claim.request());
            if (response == null || !response.correlationId().equals(claim.request().correlationId()))
                throw new AiExecutionException(AiFailureCategory.INVALID_RESPONSE, claim.request().correlationId(), null);
            var proposal = json.parse(response.text(), response.correlationId(), claim.criterionCount(), claim.sourceSnapshot());
            state.complete(claim, response, proposal);
        } catch (AiExecutionException ex) {
            state.fail(claim, ex.getCategory().name(), ex.getDiagnosticCode());
            throw ex;
        } catch (RuntimeException ex) {
            state.fail(claim, "INTERNAL_ERROR");
            throw ex;
        }
        return state.get(id);
    }
}
