# URL Shortener (local prototype)

Java 17 / Spring Boot 3 / Maven / file-based H2 / Caffeine. Local use only: Basic auth over plain HTTP (no TLS), single instance, bound to `127.0.0.1:8081`. No build, test, load or security results have been produced or claimed by this repository.

## Run

Credentials come from the environment (no default password; startup fails if unset).

```
set APP_SECURITY_USERNAME=admin
set APP_SECURITY_PASSWORD=choose-a-local-password
mvn spring-boot:run
```

(PowerShell: `$env:APP_SECURITY_PASSWORD="..."`; bash: `export ...`.) The H2 database is written to `./data/`, logs to `./logs/`.

## API

```
curl -u admin:PASSWORD -X POST http://localhost:8081/api/links -H "Content-Type: application/json" -d "{\"url\":\"https://example.com\",\"expiresAt\":\"2030-01-01T00:00:00Z\"}"
# 201 {"code":"aB3dE9xZ","shortUrl":"http://localhost:8081/aB3dE9xZ","expiresAt":"2030-01-01T00:00:00Z"}
curl -i http://localhost:8081/aB3dE9xZ                      # 302 Location / 404 unknown / 410 expired / 429 limited
curl -u admin:PASSWORD http://localhost:8081/api/links/aB3dE9xZ
curl -u admin:PASSWORD http://localhost:8081/api/links/aB3dE9xZ/analytics
curl -u admin:PASSWORD -X DELETE http://localhost:8081/api/links/aB3dE9xZ   # 204
curl http://localhost:8081/actuator/health
curl -u admin:PASSWORD http://localhost:8081/actuator/metrics
```

Invalid URLs, non-HTTP(S) schemes, hosts missing, credentials in URLs and URLs over 2048 chars return 400 `{error:"validation_error"}`. Missing/invalid credentials return 401. Custom metrics: `shortener.redirects`, `shortener.cache`, `shortener.clicks.queue.depth`, `shortener.clicks.dropped`.

## Design notes

- Codes: `SecureRandom` Base62, 8 chars, unique index plus existence check, up to `app.code.max-attempts` tries, then 503.
- Redirect lookups use a bounded Caffeine cache (size and TTL), H2 fallback; expiry is checked on every request.
- Clicks are timestamped by UTC day at enqueue, buffered in a bounded in-memory queue and flushed every second into daily counters (code, day, count only). Database write failures are counted as dropped. Unflushed clicks are not visible in analytics and may be lost on a crash; clicks are dropped if the queue is full.
- Rate limiting: in-memory token bucket per socket address, separate buckets for redirect and management paths (`app.rate-limit.*`). `X-Forwarded-For` is ignored deliberately. Health is not limited.
- Audit entries (logger `AUDIT`): create, delete and authentication failures, with actor, action, code and outcome. No secrets or IPs.
- Retention job (cron `app.retention.cron`) removes old counters. Expired and deleted link tombstones are retained so expired links remain 410 and deleted codes cannot be reused. This causes link storage growth; a production archival policy is out of scope.

## Verification procedure

1. `mvn clean verify` runs unit and Spring integration tests (validator, generator, collision/retry, token bucket, create/redirect/expiry/401/429, analytics privacy, audit, health/metrics, concurrent uniqueness).
2. Start the app as above and smoke-test with the curl commands.
3. Security review checklist: scheme abuse (`javascript:`, `file:`, `data:`) is covered by tests; additionally review log files for secrets, actuator exposure, and limiter bypass attempts manually.

## Load test (manual, local)

```
mvn spring-boot:run -Dspring-boot.run.profiles=seed     # seeds 100,000 links into a FRESH database, writes target/seed-codes.txt
# stop it, restart normally (without the seed profile), then in another terminal:
mvn test-compile
java -cp target/test-classes;target/classes com.example.shortener.LoadGenerator http://localhost:8081 target/seed-codes.txt 100 60
```

(Use `:` instead of `;` on Linux/macOS.) The tool prints status counts and p50/p95/p99 against the 100 ms p95 target, and fails if any request does not return its expected 302 or 404 status. Record the results together with CPU, RAM, disk and JVM details. The default redirect limiter (burst 200, 150/s per client) is above 100 rps from one client.

## Limitations

- Local only; Basic auth without TLS; single instance; H2; no production readiness or SLA.
- Out of scope: SSO, multi-tenancy, custom domains, malware screening, compliance certification.
- Audit entries go to the application logger `AUDIT` (console and `logs/shortener.log`, size/history rotation via `logging.logback.rollingpolicy.*`); a dedicated audit file needs a custom logback config.
- Rate-limit buckets are in memory and can reset when evicted under a very large number of distinct clients.

## Review revision

This is the human-reviewed revision of the persisted AI-generated source, not the original artifact. Spring Boot aligned to the orchestrator version; cache lookup and deletion use bounded striped locks within one instance. Local build, tests and load measurements remain unverified until executed. Use a fresh target H2 database for this revision.
