package com.agenticsdlc.orchestrator.analysis;

import com.agenticsdlc.orchestrator.ai.AiExecutionException;
import com.agenticsdlc.orchestrator.ai.AiFailureCategory;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Component
public class AnalysisJson {
    private static final Set<String> FIELDS = Set.of("normalizedRequirement", "functionalRequirements",
            "nonFunctionalRequirements", "constraints", "assumptions", "acceptanceCriteria", "risks",
            "clarificationQuestions");
    private final ObjectMapper mapper = new ObjectMapper(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8)
                    .maxStringLength(6000).maxNumberLength(32).build()).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public RequirementAnalysis parse(String raw, UUID correlationId) {
        try {
            if (raw == null || raw.length() > 65536) throw new IllegalArgumentException();
            JsonNode root = mapper.readTree(raw);
            if (root == null || !root.isObject() || root.size() != FIELDS.size()) throw new IllegalArgumentException();
            var names = root.fieldNames();
            while (names.hasNext()) if (!FIELDS.contains(names.next())) throw new IllegalArgumentException();
            return new RequirementAnalysis(string(root.get("normalizedRequirement"), 4000),
                    list(root.get("functionalRequirements"), 1, 20, 600),
                    list(root.get("nonFunctionalRequirements"), 0, 20, 600),
                    list(root.get("constraints"), 0, 20, 600),
                    list(root.get("assumptions"), 0, 20, 600),
                    list(root.get("acceptanceCriteria"), 1, 20, 600),
                    list(root.get("risks"), 0, 20, 600),
                    list(root.get("clarificationQuestions"), 0, 5, 300));
        } catch (Exception invalid) {
            throw new AiExecutionException(AiFailureCategory.INVALID_RESPONSE, correlationId, null);
        }
    }

    private static String string(JsonNode node, int max) {
        if (node == null || !node.isTextual()) throw new IllegalArgumentException();
        String value = node.textValue().strip();
        if (value.isBlank() || value.length() > max || value.indexOf('\0') >= 0) throw new IllegalArgumentException();
        return value;
    }

    private static List<String> list(JsonNode node, int min, int max, int maxLength) {
        if (node == null || !node.isArray() || node.size() < min || node.size() > max)
            throw new IllegalArgumentException();
        List<String> values = new ArrayList<>();
        Set<String> unique = new HashSet<>();
        for (JsonNode item : node) {
            String value = string(item, maxLength);
            if (!unique.add(value)) throw new IllegalArgumentException();
            values.add(value);
        }
        return List.copyOf(values);
    }

    public String write(Object value) {
        try { return mapper.writeValueAsString(value); }
        catch (Exception ex) { throw new IllegalStateException("Cannot serialize analysis data", ex); }
    }

    public List<ClarificationAnswer> readAnswers(String value) {
        try {
            return List.copyOf(mapper.readerForListOf(ClarificationAnswer.class).readValue(value));
        } catch (Exception ex) { throw new IllegalStateException("Cannot read persisted clarification data", ex); }
    }
}
