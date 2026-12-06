package com.agenticsdlc.orchestrator.workflow.contracts;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ExecutionOutputCodec {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<Map<String, String>> TYPE = new TypeReference<>() {};

    private ExecutionOutputCodec() {}

    public static String encode(Map<String, String> values) {
        try {
            return MAPPER.writeValueAsString(values);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid execution output", e);
        }
    }

    public static Map<String, String> decode(String value) {
        if (value == null || value.isBlank()) return Map.of();
        if (value.stripLeading().startsWith("{")) {
            try {
                return Map.copyOf(MAPPER.readValue(value, TYPE));
            } catch (JsonProcessingException e) {
                throw new IllegalArgumentException("Invalid persisted execution output", e);
            }
        }
        // Compatibility with earlier synthetic key=value output records.
        Map<String, String> legacy = new LinkedHashMap<>();
        for (String line : value.split("\n")) {
            int separator = line.indexOf('=');
            if (separator <= 0) throw new IllegalArgumentException("Invalid legacy execution output");
            legacy.put(line.substring(0, separator), line.substring(separator + 1));
        }
        return Map.copyOf(legacy);
    }
}
