package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.ai.*;
import com.agenticsdlc.orchestrator.model.*;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PlanJsonTests {
    static final String VALID = """
        {"architecture":"Layered Spring Boot application","components":["REST controller"],
         "apis":["POST /links"],"dataFlows":["Controller to database"],
         "decisions":[{"title":"Persistence","choice":"H2","rationale":"Local operation","alternatives":["PostgreSQL"]}],
         "risks":["Single instance"],"tasks":[
           {"id":"I","name":"Implement","description":"Create link API","type":"IMPLEMENTATION","dependsOn":[],"acceptanceCriteria":[1]},
           {"id":"T","name":"Test","description":"Test link creation","type":"TESTING","dependsOn":["I"],"acceptanceCriteria":[1]},
           {"id":"S","name":"Security","description":"Validate URL input","type":"SECURITY_VALIDATION","dependsOn":["I"],"acceptanceCriteria":[]},
           {"id":"D","name":"Docs","description":"Write setup","type":"DOCUMENTATION","dependsOn":["I"],"acceptanceCriteria":[]},
           {"id":"R","name":"Release","description":"Review build evidence","type":"RELEASE_READINESS","dependsOn":["T","S","D"],"acceptanceCriteria":[]}]}
        """;
    private final PlanJson json = new PlanJson();
    private final UUID correlation = UUID.randomUUID();
    @Test void validProposalRoundTripAndServerOwnedRisk() {
        var plan = json.parse(VALID, correlation, 1);
        assertEquals(5, plan.tasks().size());
        assertEquals(RiskLevel.HIGH, plan.tasks().get(0).risk());
        assertTrue(plan.tasks().get(0).approvalRequired());
        assertTrue(plan.tasks().get(4).approvalRequired());
        assertEquals(plan, json.readStored(json.write(plan)));
    }
    @Test void rejectsCyclesUnknownReferencesAndDuplicates() {
        invalid(VALID.replace("\"dependsOn\":[]", "\"dependsOn\":[\"R\"]"), 1);
        invalid(VALID.replace("\"dependsOn\":[\"I\"]", "\"dependsOn\":[\"X\"]"), 1);
        invalid(VALID.replace("\"id\":\"D\"", "\"id\":\"I\""), 1);
        invalid(VALID.replace("[\"T\",\"S\",\"D\"]", "[\"T\",\"S\",\"D\",\"D\"]"), 1);
    }
    @Test void rejectsMissingCoverageAndDisconnectedRelease() {
        invalid(VALID, 2);
        invalid(VALID.replace("[\"T\",\"S\",\"D\"]", "[\"T\",\"S\"]"), 1);
        invalid(VALID.replace("\"dependsOn\":[\"I\"]", "\"dependsOn\":[]"), 1);
    }
    @Test void rejectsExtraFieldsAndUntrustedPermissionClaims() {
        invalid(VALID.replace("\"type\":\"IMPLEMENTATION\"", "\"type\":\"IMPLEMENTATION\",\"approvalRequired\":false"), 1);
        invalid(VALID + "{}", 1);
        invalid("```json\n" + VALID + "\n```", 1);
        invalid(VALID.replace("\"architecture\":\"Layered Spring Boot application\"", "\"architecture\":\"x\",\"architecture\":\"y\""), 1);
    }
    @Test void brownfieldEvidenceMustQuoteActualSelectedSource() {
        String path = "src/main/java/demo/LinkService.java";
        var source = new SourceSnapshot(java.util.List.of(new SourceSnapshot.SourceFile(path, "hash", "class LinkService {}")));
        String raw = VALID.strip().substring(0, VALID.strip().length() - 1) +
                ",\"sourceFindings\":[{\"path\":\"" + path + "\",\"evidence\":\"class LinkService\",\"finding\":\"Existing service type\"}]}";
        assertEquals(1, json.parse(raw, correlation, 1, source).sourceFindings().size());
        assertThrows(AiExecutionException.class, () -> json.parse(raw.replace("class LinkService", "class Invented"), correlation, 1, source));
        assertThrows(AiExecutionException.class, () -> json.parse(raw.replace(path, "unknown.java"), correlation, 1, source));
        assertThrows(AiExecutionException.class, () -> json.parse(VALID, correlation, 1, source));
    }
    @Test void diagnosticCodesIdentifyRejectedRulesWithoutRawContent() {
        var missing = assertThrows(AiExecutionException.class, () -> json.parse(VALID, correlation, 2));
        assertEquals("INCOMPLETE_TEST_CRITERIA_COVERAGE", missing.getDiagnosticCode());
        var malformed = assertThrows(AiExecutionException.class, () -> json.parse("not JSON private-marker", correlation, 1));
        assertEquals("JSON_SYNTAX_OR_TRAILING_CONTENT", malformed.getDiagnosticCode());
        assertFalse(malformed.getMessage().contains("private-marker"));
        var extra = assertThrows(AiExecutionException.class, () -> json.parse(VALID.replace("\"architecture\":", "\"extra\":0,\"architecture\":"), correlation, 1));
        assertEquals("ROOT_SCHEMA", extra.getDiagnosticCode());
    }
    @Test void compactRetryGuideNumbersEveryCriterion() {
        String guide = PlanningPrompt.compactRetryGuide(9);
        assertTrue(guide.contains("[1, 2, 3, 4, 5, 6, 7, 8, 9]"));
        assertTrue(guide.contains("T6 RELEASE_READINESS [T3,T4,T5]"));
    }
    private void invalid(String raw, int criteria) {
        var ex = assertThrows(AiExecutionException.class, () -> json.parse(raw, correlation, criteria));
        assertEquals(AiFailureCategory.INVALID_RESPONSE, ex.getCategory());
    }
}
