package com.agenticsdlc.orchestrator.analysis;

import com.agenticsdlc.orchestrator.ai.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
public class RequirementAnalysisService {
    private final AiProvider provider;
    private final AnalysisJson json;
    private final RequirementAnalysisState state;

    public RequirementAnalysisService(AiProvider provider, AnalysisJson json, RequirementAnalysisState state) {
        this.provider = provider;
        this.json = json;
        this.state = state;
    }

    @Transactional(propagation = Propagation.NEVER)
    public RequirementAnalysisResponse analyze(UUID workflowId, ClarificationRequest clarification) {
        var claim = state.claim(workflowId, clarification);
        try {
            AiResponse response = provider.execute(claim.request());
            if (response == null || !response.correlationId().equals(claim.request().correlationId()))
                throw new AiExecutionException(AiFailureCategory.INVALID_RESPONSE, claim.request().correlationId(), null);
            state.complete(claim, response, json.parse(response.text(), response.correlationId()));
        } catch (AiExecutionException ex) {
            state.fail(claim, ex.getCategory().name());
            throw ex;
        } catch (RuntimeException ex) {
            state.fail(claim, "INTERNAL_ERROR");
            throw ex;
        }
        return state.get(workflowId);
    }
}
