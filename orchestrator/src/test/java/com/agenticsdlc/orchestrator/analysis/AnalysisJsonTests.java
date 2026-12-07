package com.agenticsdlc.orchestrator.analysis;

import com.agenticsdlc.orchestrator.ai.AiExecutionException;
import com.agenticsdlc.orchestrator.ai.AiFailureCategory;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class AnalysisJsonTests {
    static final String VALID = """
            {"normalizedRequirement":"Build short URLs","functionalRequirements":["Create links"],
             "nonFunctionalRequirements":[],"constraints":[],"assumptions":[],
             "acceptanceCriteria":["Redirect to target"],"risks":[],"clarificationQuestions":[]}
            """;
    private final AnalysisJson json = new AnalysisJson();
    private final UUID id = UUID.randomUUID();

    @Test void validObjectAndRoundTrip() {
        var analysis = json.parse(VALID, id);
        assertEquals("Build short URLs", analysis.normalizedRequirement());
        assertEquals(analysis, json.parse(json.write(analysis), id));
        assertThrows(UnsupportedOperationException.class, () -> analysis.functionalRequirements().add("other"));
    }
    @Test void rejectsWrongTypeMissingUnknownAndDuplicateFields() {
        invalid(VALID.replace("[\"Create links\"]", "[123]"));
        invalid(VALID.replace("\"risks\":[],", ""));
        invalid(VALID.replace("\"risks\":[]", "\"extra\":[]"));
        invalid(VALID.replace("\"risks\":[]", "\"risks\":[],\"risks\":[]"));
    }
    @Test void rejectsFencesTrailingObjectsAndInvalidLists() {
        invalid("```json\n" + VALID + "\n```");
        invalid(VALID + "{}");
        invalid(VALID.replace("[\"Create links\"]", "[]"));
        invalid(VALID.replace("[\"Create links\"]", "[\"Create links\",\"Create links\"]"));
        invalid(VALID.replace("[\"Create links\"]", "[null]"));
    }
    @Test void rejectsOversizedAndBlankValues() {
        invalid(VALID.replace("Build short URLs", " "));
        invalid(VALID.replace("Build short URLs", "x".repeat(4001)));
        invalid(VALID.replace("Create links", "x".repeat(601)));
        invalid(" ".repeat(65537));
    }
    private void invalid(String value) {
        AiExecutionException ex = assertThrows(AiExecutionException.class, () -> json.parse(value, id));
        assertEquals(AiFailureCategory.INVALID_RESPONSE, ex.getCategory());
        assertEquals(id, ex.getCorrelationId());
    }
}
