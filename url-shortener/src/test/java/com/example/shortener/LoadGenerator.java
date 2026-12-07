package com.example.shortener;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

/**
 * Standalone load generator (JDK only). Args: [baseUrl] [codesFile] [rps] [seconds].
 * Mix: 80% random seeded codes, 15% a hot set of 100 codes, 5% unknown codes.
 */
public class LoadGenerator {

    public static void main(String[] args) throws Exception {
        String base = args.length > 0 ? args[0] : "http://localhost:8081";
        Path codesFile = Path.of(args.length > 1 ? args[1] : "target/seed-codes.txt");
        int rps = args.length > 2 ? Integer.parseInt(args[2]) : 100;
        int seconds = args.length > 3 ? Integer.parseInt(args[3]) : 60;

        if (rps < 1 || rps > 1000 || seconds < 1 || seconds > 300) throw new IllegalArgumentException("Invalid load bounds");
        List<String> codes = Files.readAllLines(codesFile);
        if (codes.isEmpty()) throw new IllegalArgumentException("No seed codes");
        String unknown = "ZZZZZZZZ";
        java.util.Set<String> existing = new java.util.HashSet<>(codes);
        while (existing.contains(unknown)) unknown = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        final String missing = unknown;
        AtomicInteger unexpected = new AtomicInteger();
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        ConcurrentLinkedQueue<Long> latenciesMicros = new ConcurrentLinkedQueue<>();
        ConcurrentLinkedQueue<Long> redirectMicros = new ConcurrentLinkedQueue<>();
        Map<Integer, AtomicInteger> statuses = new ConcurrentHashMap<>();
        List<CompletableFuture<?>> futures = new ArrayList<>();

        int total = rps * seconds;
        long intervalNanos = 1_000_000_000L / rps;
        long start = System.nanoTime();
        for (int i = 0; i < total; i++) {
            long target = start + i * intervalNanos;
            long wait;
            while ((wait = target - System.nanoTime()) > 0) {
                LockSupport.parkNanos(wait);
            }
            String code = pick(codes, missing);
            int expected = code.equals(missing) ? 404 : 302;
            HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/" + code)).timeout(java.time.Duration.ofSeconds(5)).GET().build();
            long sent = System.nanoTime();
            futures.add(client.sendAsync(req, HttpResponse.BodyHandlers.discarding()).handle((resp, err) -> {
                int status = err == null ? resp.statusCode() : -1;
                statuses.computeIfAbsent(status, k -> new AtomicInteger()).incrementAndGet();
                if (status != expected) unexpected.incrementAndGet();
                if (err == null && status == expected) {
                    long elapsed = (System.nanoTime() - sent) / 1000;
                    latenciesMicros.add(elapsed);
                    if (status == 302) redirectMicros.add(elapsed);
                }
                return null;
            }));
        }
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

        long[] sorted = latenciesMicros.stream().mapToLong(Long::longValue).sorted().toArray();
        System.out.println("requests=" + total + " completed=" + sorted.length);
        System.out.println("statuses=" + new TreeMap<>(statuses));
        if (sorted.length == 0) {
            System.out.println("no successful responses");
            throw new IllegalStateException("No expected responses");
        }
        double p95 = percentile(sorted, 0.95);
        System.out.printf("p50=%.2f ms p95=%.2f ms p99=%.2f ms max=%.2f ms%n", percentile(sorted, 0.50), p95,
                percentile(sorted, 0.99), Arrays.stream(sorted).max().getAsLong() / 1000.0);
        System.out.println("unexpected responses=" + unexpected.get());
        long[] redirects = redirectMicros.stream().mapToLong(Long::longValue).sorted().toArray();
        double redirectP95 = redirects.length == 0 ? Double.POSITIVE_INFINITY : percentile(redirects, 0.95);
        System.out.printf("redirect-only p95=%.2f ms%n", redirectP95);
        boolean passed = unexpected.get() == 0 && sorted.length == total && redirectP95 < 100.0;
        System.out.println("p95 and response correctness target: " + (passed ? "MET" : "NOT MET"));
        if (!passed) throw new IllegalStateException("Load validation failed");
    }

    private static String pick(List<String> codes, String missing) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int roll = r.nextInt(100);
        if (roll < 5) {
            return missing;
        }
        if (roll < 20) {
            return codes.get(r.nextInt(Math.min(100, codes.size())));
        }
        return codes.get(r.nextInt(codes.size()));
    }

    private static double percentile(long[] sorted, double p) {
        int idx = (int) Math.ceil(p * sorted.length) - 1;
        return sorted[Math.max(0, idx)] / 1000.0;
    }
}
