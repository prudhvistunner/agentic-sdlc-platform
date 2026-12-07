# Agentic SDLC Engineering Platform

A governed, local software-engineering prototype that transforms natural-language requirements into reviewable architecture, source artifacts, and validation evidence. The included URL shortener is a runnable, separately built Spring Boot application.

**Delivery snapshot: 7 December 2026** · Java 17 · Spring Boot 3.5.16 · Maven · H2 · GitHub Copilot CLI

## Start here

| Document | Purpose |
|---|---|
| [Setup and demonstration](docs/SETUP.md) | Fresh-clone commands, credentials, API flows and local execution |
| [Architecture](docs/ARCHITECTURE.md) | Components, data flows, engineering decisions and boundaries |
| [Validation evidence](docs/DELIVERY_EVIDENCE.md) | Actual test results, scenario demonstrations, timings and limitations |
| [Requirements traceability](docs/REQUIREMENTS_TRACEABILITY.md) | Implemented versus demonstrated capabilities |
| [Reviewed URL shortener](url-shortener/README.md) | Original fingerprint-bound application instructions |

The target README is intentionally preserved byte-for-byte as part of the approved 36-file artifact; its earlier statements about tests being unverified are superseded by the dated delivery evidence above.

## Architecture at a glance

![Logical architecture](docs/diagrams/architecture.png)

The orchestrator accepts requirements, preserves clarification and decision lineage, validates AI-proposed dependency graphs, and requires version-bound operator approval before generation. Source generation supports a batch lane and a sequential dependency-ordered task-drafting lane. Reviewed source is executed by a bounded Maven subprocess; a separate executable verification DAG joins independent checks before a separately approved local source handoff. The synthetic scheduler is a distinct deterministic demonstration, not evidence of AI implementation execution.

## Quick start

From the repository root with Java 17 and Maven 3.9.x:

```powershell
mvn -version
mvn -pl orchestrator clean verify
mvn -pl orchestrator spring-boot:run
```

Health: `http://127.0.0.1:8080/actuator/health`. AI is disabled by default. The local Copilot CLI and an authenticated account are required only for live AI calls; see setup for safe configuration. The standard tests use deterministic fixtures.

For the independently runnable target, open a second terminal:

```powershell
cd url-shortener
mvn clean verify "-Dapp.security.username=admin" "-Dapp.security.password=test-password"
$env:APP_SECURITY_USERNAME = 'admin'
$secret = Read-Host 'Choose a local password' -AsSecureString
$env:APP_SECURITY_PASSWORD = [System.Net.NetworkCredential]::new('', $secret).Password
mvn spring-boot:run
```

Target health: `http://127.0.0.1:8081/actuator/health`. The root Maven aggregator builds only the orchestrator; build the target separately.

## Recorded validation

- Orchestrator: 112 tests passed, zero failures/errors/skips (25 Surefire suites in the delivery snapshot).
- Reviewed target: 35 tests passed, zero failures/errors/skips; all 36 source-file hashes match the approved manifest.
- Independent security probe: 5 tests passed, zero failures/errors/skips; all five verification nodes passed in 39.60 seconds.
- Local load demonstration: 100,000 seeded links, 6,000 completed mixed requests, no unexpected responses, redirect p95 5.20 ms versus a 100 ms target. The workload was scheduled at 100 requests/s, not 100 successful redirects/s.
- Three scenario paths exercised: ambiguous requirement through reviewed prototype handoff; brownfield analysis and source-driven replan; greenfield planning recovery and first task draft. These have different demonstrated completion boundaries.

## Local-only boundaries

This is a time-boxed prototype, not a production deployment. Full release authorization remains false. Complete AI-planned task execution, full brownfield modifications, runtime/deployment rollback and three complete end-to-end runs are outside the demonstrated evidence. See traceability for exact boundaries. Do not commit local H2 databases, tokens, raw logs, original confidential assignment materials or Maven build output. Use only authorized sample requirements with the AI provider.

## Detailed design notes

[Source review](docs/GENERATED_SOURCE_REVIEW.md) · [Evidence](docs/WORKFLOW_EVIDENCE.md) · [Source replanning](docs/SOURCE_REPLANNING.md) · [Planning retry](docs/PLANNING_RETRY.md) · [Diagnostics](docs/PLANNING_DIAGNOSTICS.md) · [Task drafting](docs/TASK_DRAFT_EXECUTION.md) · [Verification DAG](docs/VERIFICATION_DAG.md) · [Prototype handoff](docs/PROTOTYPE_HANDOFF.md)
