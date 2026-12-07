package com.agenticsdlc.orchestrator.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.*;

public final class CopilotCliProvider implements AiProvider {
    private static final Logger LOG = LoggerFactory.getLogger(CopilotCliProvider.class);
    private static final String PROVIDER = "github-copilot-cli";
    private final AiProperties properties;
    private final Semaphore permits;
    private final ProcessLauncher launcher;

    public CopilotCliProvider(AiProperties properties) {
        this(properties, ProcessBuilder::start);
    }

    CopilotCliProvider(AiProperties properties, ProcessLauncher launcher) {
        this.properties = Objects.requireNonNull(properties);
        this.launcher = Objects.requireNonNull(launcher);
        this.permits = new Semaphore(properties.maxConcurrent());
    }

    @FunctionalInterface
    interface ProcessLauncher {
        Process start(ProcessBuilder builder) throws IOException;
    }

    @Override
    public AiResponse execute(AiRequest request) {
        Objects.requireNonNull(request);
        UUID id = request.correlationId();
        if (!properties.enabled()) throw failure(AiFailureCategory.DISABLED, id);
        if (Thread.currentThread().isInterrupted()) throw failure(AiFailureCategory.INTERRUPTED, id);
        if (request.prompt().length() > properties.maxPromptBytes() || request.prompt().indexOf('\0') >= 0
                || request.prompt().getBytes(StandardCharsets.UTF_8).length > properties.maxPromptBytes()) {
            throw failure(AiFailureCategory.INVALID_REQUEST, id);
        }
        if (!permits.tryAcquire()) throw failure(AiFailureCategory.BUSY, id);

        long started = System.nanoTime();
        long deadline = started + properties.timeout().toNanos();
        Path directory = null;
        Process process = null;
        ExecutorService drains = null;
        try {
            directory = createWorkspace();
            ProcessBuilder builder = new ProcessBuilder(command(request.prompt()));
            builder.directory(directory.toFile());
            configureEnvironment(builder.environment());
            try {
                process = launcher.start(builder);
            } catch (IOException e) {
                throw failure(AiFailureCategory.EXECUTABLE_UNAVAILABLE, id);
            }
            process.getOutputStream().close();
            Process child = process;
            CompletableFuture<Void> overflow = new CompletableFuture<>();
            drains = Executors.newFixedThreadPool(2, runnable -> {
                Thread t = new Thread(runnable, "copilot-output-drain");
                t.setDaemon(true);
                return t;
            });
            Future<byte[]> stdout = drains.submit(() -> readBounded(child.getInputStream(), overflow));
            Future<byte[]> stderr = drains.submit(() -> readBounded(child.getErrorStream(), overflow));
            CompletableFuture.anyOf(child.onExit(), overflow).get(remaining(deadline), TimeUnit.NANOSECONDS);
            if (overflow.isDone()) throw failure(AiFailureCategory.OUTPUT_LIMIT_EXCEEDED, id);
            String out = new String(stdout.get(remaining(deadline), TimeUnit.NANOSECONDS), StandardCharsets.UTF_8).strip();
            String err = new String(stderr.get(remaining(deadline), TimeUnit.NANOSECONDS), StandardCharsets.UTF_8);
            if (overflow.isDone()) throw failure(AiFailureCategory.OUTPUT_LIMIT_EXCEEDED, id);
            int exit = child.exitValue();
            if (exit != 0) throw new AiExecutionException(classify(err + "\n" + out), id, exit);
            if (out.isBlank()) throw failure(AiFailureCategory.EMPTY_RESPONSE, id);
            Duration duration = Duration.ofNanos(System.nanoTime() - started);
            LOG.info("AI execution correlationId={} provider={} durationMs={} outcome=SUCCESS", id, PROVIDER, duration.toMillis());
            return new AiResponse(id, PROVIDER, out, duration, exit);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw loggedFailure(AiFailureCategory.INTERRUPTED, id, started);
        } catch (TimeoutException e) {
            throw loggedFailure(AiFailureCategory.TIMEOUT, id, started);
        } catch (ExecutionException e) {
            throw loggedFailure(e.getCause() instanceof OutputLimitException
                    ? AiFailureCategory.OUTPUT_LIMIT_EXCEEDED : AiFailureCategory.IO_FAILURE, id, started);
        } catch (IOException e) {
            throw loggedFailure(AiFailureCategory.IO_FAILURE, id, started);
        } catch (AiExecutionException e) {
            LOG.warn("AI execution correlationId={} provider={} durationMs={} outcome={}", id, PROVIDER,
                    Duration.ofNanos(System.nanoTime() - started).toMillis(), e.getCategory());
            throw e;
        } finally {
            try {
                if (process != null) terminate(process);
                if (drains != null) drains.shutdownNow();
                if (directory != null) removeWorkspace(directory, id);
            } finally {
                permits.release();
            }
        }
    }

    List<String> command(String prompt) {
        List<String> args = new ArrayList<>(List.of(properties.executable(), "--silent", "--no-ask-user",
                "--disable-builtin-mcps", "--disable-mcp-server=computer-use", "--no-custom-instructions",
                "--no-auto-update", "--disallow-temp-dir", "--available-tools=ask_user",
                "--deny-tool=shell,write,read,url"));
        for (String name : properties.disabledMcpServers()) args.add("--disable-mcp-server=" + name);
        if (properties.model() != null && !properties.model().isBlank()) args.add("--model=" + properties.model());
        args.add("--prompt=" + prompt);
        return List.copyOf(args);
    }

    private void configureEnvironment(Map<String, String> env) {
        env.keySet().removeIf(key -> {
            String k = key.toUpperCase(Locale.ROOT);
            return k.equals("AGENTIC_GOVERNANCE_TOKEN") || k.equals("AGENTIC.GOVERNANCE.TOKEN") || k.startsWith("COPILOT_ALLOW_") || k.equals("COPILOT_CUSTOM_INSTRUCTIONS_DIRS")
                    || k.equals("COPILOT_ENABLE_MEMORY") || k.equals("COPILOT_ASSISTED_APPROVAL");
        });
        env.put("COPILOT_AUTO_UPDATE", "false");
        env.put("COPILOT_ALLOW_ALL", "false");
        env.put("COPILOT_ASSISTED_APPROVAL", "false");
        if (properties.copilotHome() != null) env.put("COPILOT_HOME", properties.copilotHome().toString());
    }

    private Path createWorkspace() throws IOException {
        Path parent = properties.workingDirectory();
        Files.createDirectories(parent);
        Path real = parent.toRealPath();
        for (Path p = real; p != null; p = p.getParent()) {
            if (Files.exists(p.resolve(".git"))) throw new IOException("AI workspace must be outside a Git repository");
        }
        return Files.createTempDirectory(real, "request-");
    }

    private byte[] readBounded(InputStream stream, CompletableFuture<Void> overflow) throws IOException {
        try (stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int n;
            while ((n = stream.read(buffer)) != -1) {
                if (n > properties.maxOutputBytes() - output.size()) {
                    overflow.complete(null);
                    throw new OutputLimitException();
                }
                output.write(buffer, 0, n);
            }
            return output.toByteArray();
        }
    }

    private static long remaining(long deadline) throws TimeoutException {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) throw new TimeoutException();
        return remaining;
    }

    private static void terminate(Process process) {
        // Descendants may escape or outlive the parent; this is best-effort, not a sandbox.
        try {
            process.descendants().forEach(handle -> {
                try { handle.destroyForcibly(); } catch (RuntimeException ignored) { }
            });
        } catch (RuntimeException ignored) { }
        try { if (process.isAlive()) process.destroyForcibly(); } catch (RuntimeException ignored) { }
        // The process pipe readers own stdout/stderr. Avoid blocking the caller on a pipe held by a descendant.
        try { process.getOutputStream().close(); } catch (IOException ignored) { }
    }

    private static void removeWorkspace(Path path, UUID id) {
        try (var entries = Files.walk(path)) {
            for (Path entry : entries.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(entry);
        } catch (IOException | RuntimeException e) {
            LOG.warn("AI workspace cleanup incomplete correlationId={}", id);
        }
    }

    static AiFailureCategory classify(String diagnostic) {
        String lower = diagnostic.toLowerCase(Locale.ROOT);
        if (lower.contains("not logged in") || lower.contains("authentication failed")
                || lower.contains("not authenticated") || lower.contains("unauthorized")) return AiFailureCategory.AUTHENTICATION;
        if (lower.contains("rate limit") || lower.contains("quota exceeded") || lower.contains("quota exhausted")
                || lower.contains("usage limit")) return AiFailureCategory.QUOTA_OR_RATE_LIMIT;
        if (lower.contains("unknown option") || lower.contains("unrecognized option")
                || lower.contains("unknown argument")) return AiFailureCategory.INVALID_CONFIGURATION;
        return AiFailureCategory.NON_ZERO_EXIT;
    }

    private static AiExecutionException failure(AiFailureCategory category, UUID id) {
        return new AiExecutionException(category, id, null);
    }

    private static AiExecutionException loggedFailure(AiFailureCategory category, UUID id, long started) {
        LOG.warn("AI execution correlationId={} provider={} durationMs={} outcome={}", id, PROVIDER,
                Duration.ofNanos(System.nanoTime() - started).toMillis(), category);
        return failure(category, id);
    }

    private static final class OutputLimitException extends IOException { }
}
