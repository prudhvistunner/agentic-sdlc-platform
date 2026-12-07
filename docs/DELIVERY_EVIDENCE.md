# Engineering validation and scenario evidence

**Snapshot date:** 7 December 2026. Results below are from the uploaded repository's Surefire XML and actual local API/terminal transcripts. They are historical observed results, not a new execution on the reviewer’s machine. Raw logs, local databases, tokens and confidential assignment materials are intentionally excluded. Fresh clones require new workflow IDs and operator credentials.

## Test results

| Suite | Tests | Failures | Errors | Skipped | Evidence |
|---|---:|---:|---:|---:|---|
| Orchestrator regression | 112 | 0 | 0 | 0 | 25 Surefire XML reports, latest uploaded working tree |
| URL shortener regression | 35 | 0 | 0 | 0 | 6 Surefire XML reports, also recorded by actual orchestrator Maven validation |
| Independent security probe | 5 | 0 | 0 | 0 | Live persisted verification response, separate Maven execution |

The suites total 152 passing test executions; do not interpret this as 152 distinct acceptance requirements. Orchestrator tests include deterministic provider/process fixtures, workflow persistence, lifecycle, DAG scheduling, gates, approval, planning retry/diagnostics, task drafting, evidence and handoff. Target tests: ApiIntegrationTest 8; LinkServiceTest 5; RateLimitIntegrationTest 2; ShortCodeGeneratorTest 2; TokenBucketTest 1; UrlValidatorTest 17. Security probe exercises management auth, invalid URL input/no persistence, expired links, forwarded-address rate-limit bypass and health/metrics access. It is not a comprehensive vulnerability assessment.

## Scenario 1 — ambiguous requirement and runnable prototype

Input: "Build a fast, secure, enterprise-ready URL shortener." Live requirement analysis asked five material clarification questions. Scope was resolved to Java 17/Spring Boot/Maven, file H2/Caffeine, local management Basic auth, aggregate analytics, expiry, validation, rate limits and reliability. Requirements version 2 and plan version 1 produced 17 tasks. Human plan approval was bound to the proposal fingerprint. Actual Copilot generated 36 files (252.818 s provider duration). Independent source review corrected cache/delete races, tombstones, click accounting, load assertions and test boundary coverage. The actual reviewed Maven build passed 35 tests in 45.810 s (persisted elapsed time).

The real verification DAG passed all five nodes in 39.602 s: artifact integrity, independent security probe (5 tests), README structural check, performance evidence consistency and join. Security, documentation and performance branches overlapped; the join began only after all predecessors passed. Separate operator approval authorized download of the exact reviewed source archive (31,120 bytes). The 36 files in the submitted target directory were independently compared byte-for-byte against the approved SHA-256 manifest and all matched.

Recorded workflow ID: `7e38f885-f96d-4632-8afd-9821fe9c0cb5`; build `2fd0c07e-f7c3-4e5e-b500-e024bd330af1`; verification `133c9197-a98b-4c1b-ace3-3089c805a95a`; reviewed fingerprint `f56da0da73a43f8ec957dd009453e5e31a5feef95fdc88792202ad44e4e69d6d`. `prototypeHandoffAuthorized=true`, `releaseAuthorized=false`. These IDs refer to the original local database, not a fresh clone. This path uses batch generation and separate verification, not a full AI-planned implementation DAG.

## Scenario 2 — brownfield reasoning and upstream source change

Input: add optional UTC `expiresAt`, preserve 302 for active and 404 for unknown, return 410 for expired, retain expired records. The provider inspected `LinkService.java` and `RedirectController.java` from the included small source fixture and acknowledged the unseen creation endpoint. The first plan had 11 tasks. A temporary copy was changed from `links.put(code, destination)` to `links.putIfAbsent(code, destination)`. The system detected exactly one changed SHA-256, kept the requirement version, preserved the old proposal, and advanced the plan from V1 to V2. Real Copilot replanning succeeded in 36.999 s with 13 tasks, a first-write-wins architectural decision and duplicate-write compatibility tests. Fresh approval was PENDING. This demonstrates actual codebase evidence and governed pre-execution replanning, not an implemented or tested brownfield feature.

## Scenario 3 — greenfield recovery and task-scoped generation

Input: compact Java 17/Spring Boot in-memory shortener with create, redirect and aggregate analytics, collision-safe random codes, Basic auth, tests and README. One analysis round succeeded in 20.023 s, producing 12 functional requirements and nine acceptance criteria. Planning V1 and V2 failed with `INVALID_RESPONSE`. Two authorized retries retained the same requirement analysis and both failed attempts. Duplicate retry returned 409. V3 succeeded in 21.611 s with six tasks and all nine criteria mapped. Approval succeeded. T1 drafted `pom.xml`, application entry point and `application.properties` in 9.221 s, persisted input/output fingerprints, and exposed T2 as READY. Remaining task drafts and independent validation for this separate candidate were not observed. T1's Spring Boot 3.3.5 choice is not the validated 3.5.16 target. The earlier failure's exact validation rule was not captured; diagnostic codes were added before V3.

## Performance evidence: reviewed target

| Measurement | Observed |
|---|---:|
| Seeded links | 100,000 |
| Scheduled rate / duration | 100 requests/s / 60 s |
| Scheduled / completed requests | 6,000 / 6,000 |
| Expected 302 / expected 404 | 5,710 / 290 |
| Unexpected responses | 0 |
| Mixed p50 / p95 / p99 / max | 3.57 / 5.19 / 6.83 / 96.67 ms |
| Redirect-only p95 | 5.20 ms (target 100 ms) |

The redirect-only p95 was 94.8% below target on this local workload. The performance record is operator-attested and checked for arithmetic, transcript hash and matching build fingerprint. The orchestrator did not independently measure throughput. Scheduled rate is not measured sustained successful redirect throughput; no production load/SLA claim. Host CPU/RAM and independently measured elapsed throughput were not captured.

## Reliability measurements and limits

- Greenfield planning: one successful terminal attempt out of three (33.3%), two retries, recovery from initial failure completion to eventual planning success: 14 min 53.499 s including human intervention and idle time. This is an observed planning recovery interval, not a system-wide MTTR.
- The ambiguous workflow's successful build had no observed build retries or recovered build failures. Mean build recovery remains null; do not interpret it as zero.
- Full end-to-end workflow completion and actual deployment rollback were not recorded. The completed time-boxed submission is a working local prototype, with a separately authorized source handoff rather than a production release.

Refer to [requirements traceability](REQUIREMENTS_TRACEABILITY.md) for the evidence boundaries and [setup](SETUP.md) for reproducibility.
