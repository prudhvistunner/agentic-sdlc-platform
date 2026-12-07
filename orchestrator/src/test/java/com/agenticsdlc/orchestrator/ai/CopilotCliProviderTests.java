package com.agenticsdlc.orchestrator.ai;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CopilotCliProviderTests {
    @TempDir Path temp;

    private AiProperties settings(boolean enabled, Duration timeout, int maxOutput, int maxConcurrent) {
        return new AiProperties(enabled, "copilot", null, temp, null, timeout, maxConcurrent,
                8000, maxOutput, List.of("test-mcp"), false);
    }

    private static AiRequest request() {
        return new AiRequest(UUID.randomUUID(), "Return AGENT_READY; do not use tools");
    }

    static Process fixture(String mode, ProcessBuilder original) throws IOException {
        Path executable = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win") ? "java.exe" : "java");
        Path classes;
        try {
            classes = Path.of(FakeCopilotProcess.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (java.net.URISyntaxException e) {
            throw new IOException(e);
        }
        return new ProcessBuilder(executable.toString(), "-cp", classes.toString(), FakeCopilotProcess.class.getName(), mode)
                .directory(original.directory()).start();
    }

    private CopilotCliProvider provider(String mode) {
        return new CopilotCliProvider(settings(true, Duration.ofSeconds(5), 262144, 2),
                b -> fixture(mode, b));
    }

    private void assertFailure(AiFailureCategory category, CopilotCliProvider provider) {
        assertEquals(category, assertThrows(AiExecutionException.class, () -> provider.execute(request())).getCategory());
    }

    @Test void successAndRestrictedCommand() throws Exception {
        AtomicReference<List<String>> args = new AtomicReference<>();
        AtomicReference<Path> work = new AtomicReference<>();
        CopilotCliProvider provider = new CopilotCliProvider(settings(true, Duration.ofSeconds(5), 262144, 2), b -> {
            args.set(List.copyOf(b.command()));
            work.set(b.directory().toPath());
            assertEquals("false", b.environment().get("COPILOT_ALLOW_ALL"));
            assertEquals("false", b.environment().get("COPILOT_ASSISTED_APPROVAL"));
            return fixture("success", b);
        });
        AiRequest request = request();
        AiResponse response = provider.execute(request);
        assertEquals(request.correlationId(), response.correlationId());
        assertEquals("AGENT_READY", response.text());
        assertEquals(0, response.exitCode());
        assertTrue(args.get().containsAll(List.of("--no-ask-user", "--disable-builtin-mcps",
                "--no-custom-instructions", "--available-tools=ask_user", "--deny-tool=shell,write,read,url",
                "--disable-mcp-server=test-mcp", "--disable-mcp-server=computer-use", "--prompt=" + request.prompt())));
        assertFalse(args.get().contains("--allow-all-tools"));
        assertFalse(Files.exists(work.get()));
        assertFalse(response.toString().contains("AGENT_READY"));
        assertFalse(request.toString().contains(request.prompt()));
    }

    @Test void disabledNeverLaunches() {
        assertFailure(AiFailureCategory.DISABLED, new CopilotCliProvider(settings(false, Duration.ofSeconds(5), 1024, 1),
                b -> { fail("Disabled provider launched a subprocess"); return null; }));
    }

    @Test void missingExecutableAndPermitRelease() {
        AtomicBoolean first = new AtomicBoolean(true);
        CopilotCliProvider provider = new CopilotCliProvider(settings(true, Duration.ofSeconds(5), 1024, 1), b -> {
            if (first.getAndSet(false)) throw new IOException("not found");
            return fixture("success", b);
        });
        assertFailure(AiFailureCategory.EXECUTABLE_UNAVAILABLE, provider);
        assertEquals("AGENT_READY", provider.execute(request()).text());
    }

    @Test void nonzeroExitClassification() {
        assertFailure(AiFailureCategory.AUTHENTICATION, provider("auth"));
        assertFailure(AiFailureCategory.QUOTA_OR_RATE_LIMIT, provider("quota"));
        assertFailure(AiFailureCategory.NON_ZERO_EXIT, provider("unknown"));
    }

    @Test void emptyResponseRejected() { assertFailure(AiFailureCategory.EMPTY_RESPONSE, provider("empty")); }

    @Test void outputLimitEnforced() {
        assertFailure(AiFailureCategory.OUTPUT_LIMIT_EXCEEDED,
                new CopilotCliProvider(settings(true, Duration.ofSeconds(5), 1024, 1), b -> fixture("overflow", b)));
    }

    @Test void bothStreamsDrainedWithoutDeadlock() {
        assertEquals(131072, provider("both").execute(request()).text().length());
    }

    @Test void timeoutTerminatesSubprocess() throws Exception {
        AtomicReference<Process> process = new AtomicReference<>();
        CopilotCliProvider provider = new CopilotCliProvider(settings(true, Duration.ofMillis(400), 1024, 1), b -> {
            Process p = fixture("hang", b); process.set(p); return p;
        });
        assertFailure(AiFailureCategory.TIMEOUT, provider);
        assertTrue(process.get().waitFor(5, TimeUnit.SECONDS));
    }

    @Test void concurrencyAndInterruption() throws Exception {
        CountDownLatch launched = new CountDownLatch(1);
        AtomicReference<Process> process = new AtomicReference<>();
        AtomicReference<AiFailureCategory> outcome = new AtomicReference<>();
        AtomicBoolean interrupted = new AtomicBoolean();
        CopilotCliProvider provider = new CopilotCliProvider(settings(true, Duration.ofSeconds(10), 1024, 1), b -> {
            Process p = fixture("hang", b); process.set(p); launched.countDown(); return p;
        });
        Thread first = new Thread(() -> {
            try { provider.execute(request()); }
            catch (AiExecutionException e) { outcome.set(e.getCategory()); interrupted.set(Thread.currentThread().isInterrupted()); }
        });
        first.start();
        try {
            assertTrue(launched.await(5, TimeUnit.SECONDS));
            assertFailure(AiFailureCategory.BUSY, provider);
        } finally {
            first.interrupt(); first.join(5000);
            if (process.get() != null) process.get().destroyForcibly();
        }
        assertFalse(first.isAlive());
        assertEquals(AiFailureCategory.INTERRUPTED, outcome.get());
        assertTrue(interrupted.get());
        assertTrue(process.get().waitFor(5, TimeUnit.SECONDS));
    }

    @Test void invalidLimitsAndPromptRejected() {
        assertThrows(IllegalArgumentException.class, () -> settings(true, Duration.ZERO, 1024, 1));
        assertThrows(IllegalArgumentException.class, () -> settings(true, Duration.ofSeconds(2), 1024, 0));
        CopilotCliProvider provider = new CopilotCliProvider(settings(true, Duration.ofSeconds(2), 1024, 1),
                b -> { fail("Oversized request launched a process"); return null; });
        AiRequest request = new AiRequest(UUID.randomUUID(), "é".repeat(5000));
        assertEquals(AiFailureCategory.INVALID_REQUEST,
                assertThrows(AiExecutionException.class, () -> provider.execute(request)).getCategory());
    }
}
