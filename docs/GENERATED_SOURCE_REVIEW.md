# Generated URL shortener — independent source review

> **Delivery update — 7 December 2026:** The reviewed target subsequently passed 35 Maven tests and the separate five-test probe. All 36 submitted target file hashes were checked against the approved handoff manifest. The target README is preserved as part of that exact artifact. See [delivery evidence](DELIVERY_EVIDENCE.md). The original phase notes below describe implementation and earlier validation.

## Provenance

The original 36 files (64,088 UTF-8 bytes) were recovered from the H2 generation record `6b5f204c-b873-418d-9a64-5c661eba8d44`; all 36 SHA-256 hashes matched the live generation manifest. The original DB and generated record are not modified by this replacement package. The supplied target is a reviewed revision, not the original generated output.

## Findings and changes

| Finding | Review revision |
|---|---|
| Cache miss and deletion can interleave, repopulating a deleted link | Bounded striped locks around resolution and soft deletion in a single instance |
| Physical deletion and later expiry cleanup can permit code reuse or change 410 to 404 | Retain link tombstones; deleted links return 404, expired links return 410. Counter retention remains; link storage grows. Fresh target DB recommended. |
| Click dates calculated at flush time, failures silently undercount | Capture UTC date at enqueue; serialize flushes and count failed writes as dropped. Crash loss remains possible. |
| Load generator reported p95 even on error responses and used invalid-length unknown codes | Valid eight-character absent code, finite request timeout, bounded arguments, expected status checks and redirect-only p95; fail nonzero on failure. |
| Metadata used wall clock instead of injected clock | Use the injected clock consistently. |
| Older generated Spring Boot parent | Align to the existing orchestrator's 3.5.16 version; no claim of complete vulnerability remediation. |
| Tests lacked exact expiry boundary and deletion tombstone checks | Add assertions and an exact-boundary test. |

## Complexity and residual risks

SecureRandom Base62 generation uses eight random characters, with bounded attempts and a database uniqueness constraint. Expected cached redirect lookup is O(1); indexed DB lookup typically O(log n); striped locks bound synchronization memory but can serialize unrelated codes. Cache and queue have configured size caps. Batch click aggregation is expected O(b) time and O(b) temporary memory for batch size b; per-code/day database updates are still individual operations, not a true SQL batch upsert. Analytics reads are O(d) for d retained day buckets. Seeder uses O(n) memory for code uniqueness and writes batches, but JPA identity inserts and 100,000 rows may be slow. The load generator sorts response times in O(r log r) time and stores O(r) measurements/futures for r requests; rate and duration caps bound its scope. The target is localhost-only; Basic auth without TLS is not production safe. Destination screening is limited to URI syntax and scheme/host checks, no malware detection. No distributed cache, rate limiting, durable click queue, migration or formal security scan is included. Tests and performance targets require real execution. The reviewed source was inspected, but the full target compilation and test suite were not run in this environment because Maven and required target dependencies were unavailable.

## Files changed relative to AI artifact

- `pom.xml`
- `src/main/resources/application.yml`
- `src/main/java/com/example/shortener/Link.java`
- `src/main/java/com/example/shortener/LinkCache.java`
- `src/main/java/com/example/shortener/LinkService.java`
- `src/main/java/com/example/shortener/RedirectService.java`
- `src/main/java/com/example/shortener/ClickRecorder.java`
- `src/main/java/com/example/shortener/LinkController.java`
- `src/main/java/com/example/shortener/RetentionJob.java`
- `src/test/java/com/example/shortener/LinkServiceTest.java`
- `src/test/java/com/example/shortener/ApiIntegrationTest.java`
- `src/test/java/com/example/shortener/LoadGenerator.java`
- `README.md`
