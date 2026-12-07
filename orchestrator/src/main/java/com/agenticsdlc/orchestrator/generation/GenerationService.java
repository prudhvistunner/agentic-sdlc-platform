package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.ai.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.UUID;

@Service
public class GenerationService {
    private final GenerationState state;
    private final AiProvider provider;
    private final ArtifactCodec codec;
    public GenerationService(GenerationState state,AiProvider provider,ArtifactCodec codec){this.state=state;this.provider=provider;this.codec=codec;}
    @Transactional(propagation=Propagation.NEVER)
    public GenerationResponse generate(UUID id) {
        var claim=state.claim(id);
        try {
            var response=provider.execute(claim.request());
            if(response==null || !claim.request().correlationId().equals(response.correlationId()))
                throw new AiExecutionException(AiFailureCategory.INVALID_RESPONSE,claim.request().correlationId(),null);
            var artifact=codec.parse(response.text(),response.correlationId());
            state.complete(claim,response,artifact);
        } catch(AiExecutionException e){state.fail(claim,e.getCategory().name());throw e;}
        catch(RuntimeException e){state.fail(claim,"INTERNAL_ERROR");throw e;}
        return state.get(id);
    }
}
