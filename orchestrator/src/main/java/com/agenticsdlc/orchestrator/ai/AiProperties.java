package com.agenticsdlc.orchestrator.ai;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

@ConfigurationProperties("agentic.ai")
@Validated
public record AiProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("copilot") @NotBlank String executable,
        String model,
        Path workingDirectory,
        Path copilotHome,
        @DefaultValue("120s") Duration timeout,
        @DefaultValue("2") @Min(1) @Max(8) int maxConcurrent,
        @DefaultValue("8000") @Min(1) @Max(12000) int maxPromptBytes,
        @DefaultValue("262144") @Min(32) @Max(4194304) int maxOutputBytes,
        List<String> disabledMcpServers,
        @DefaultValue("false") boolean smokeTest) {

    public AiProperties {
        if (executable == null || executable.isBlank() || executable.indexOf('\0') >= 0
                || executable.length() > 1024 || executable.startsWith("-")
                || executable.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(cmd|bat|ps1)$")) {
            throw new IllegalArgumentException("Configure a native Copilot executable, not a shell script");
        }
        if (model != null && !model.isBlank() && !model.matches("[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}")) {
            throw new IllegalArgumentException("Invalid model identifier");
        }
        if (timeout == null || timeout.compareTo(Duration.ofMillis(100)) < 0
                || timeout.compareTo(Duration.ofMinutes(10)) > 0
                || maxConcurrent < 1 || maxConcurrent > 8 || maxPromptBytes < 1 || maxPromptBytes > 12000
                || maxOutputBytes < 32 || maxOutputBytes > 4194304) {
            throw new IllegalArgumentException("Invalid AI execution limits");
        }
        if (smokeTest && !enabled) {
            throw new IllegalArgumentException("AI smoke test requires enabled provider");
        }
        disabledMcpServers = disabledMcpServers == null ? List.of() : List.copyOf(disabledMcpServers);
        if (disabledMcpServers.size() > 32 || disabledMcpServers.stream()
                .anyMatch(s -> !s.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}"))) {
            throw new IllegalArgumentException("Invalid disabled MCP server name");
        }
        if (workingDirectory == null) {
            workingDirectory = Path.of(System.getProperty("java.io.tmpdir"), "agentic-sdlc-ai");
        }
        workingDirectory = workingDirectory.toAbsolutePath().normalize();
        if (copilotHome != null) {
            copilotHome = copilotHome.toAbsolutePath().normalize();
        }
    }
}
