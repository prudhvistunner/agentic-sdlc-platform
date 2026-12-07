# Workflow execution evidence

> **Delivery update — 7 December 2026:** Actual local build and mixed-load evidence were persisted. The report also includes verification runs, handoff decisions and task draft runs. See dated results; the earlier fixture checks below remain historical. See [delivery evidence](DELIVERY_EVIDENCE.md). The original phase notes below describe implementation and earlier validation.

The authenticated evidence API assembles the persisted requirement analysis, architecture planning, human approval, source generation and Maven validation attempts. It does not initiate execution or change workflow state. All timestamps and machine stage statuses are read from database records. No synthetic task events are included.

## API

- `GET /api/v1/workflows/{id}/evidence` — report, stage history, build summaries, operator performance records and metrics.
- `POST /api/v1/workflows/{id}/evidence/performance` — record an operator-attested LoadGenerator transcript for an existing PASSED build of the active plan. Requires `X-Operator-Token`, `operatorAttests=true`, `buildId`, `reviewedFingerprint`, `seededLinks`, `scheduledRps`, `scheduledSeconds`, and the six-line `transcript`.

The fingerprint identifies the persisted reviewed build, not independently measured runtime provenance. The operator is responsible for confirming that the measured application used that revision. The API validates transcript arithmetic, status totals, percentile ordering and consistency of the reported pass label. Evidence is immutable and idempotent for the same build and normalized transcript. No source edits are required and no build is rerun. Failed evidence can be recorded if the transcript has the supported format and contains at least one redirect. Unsupported outputs (for example no successful responses) are rejected rather than interpreted as a pass.

## Metrics definitions

- Stage success rate = successful machine attempts / terminal machine attempts of that stage; a successful analysis round may still require clarification. Human decisions are not included in machine success rates. These are not end-to-end workflow success rates.
- Build retry attempts = subsequent build attempts immediately following FAILED or INTERRUPTED attempts for the same generation. Recovery duration = time from first failure completion in a recovery episode to subsequent successful build completion. A null mean indicates no observed recovery episodes, not zero MTTR.
- End-to-end duration remains null until a workflow has a recorded completion time. Elapsed time since creation includes human review and idle time.
- Real rollback frequency is not measured by this module. The evidence report does not mark planned tasks as completed and does not authorize release.
- The existing LoadGenerator schedules a mixed workload with expected 302 and 404 statuses. Its p95 target and response correctness can be reported; strict sustained successful redirect throughput is not demonstrated. The configured rate is a scheduling rate, not independently measured actual throughput.

## Validation

The new source compiles at Java 17 language/API compatibility. Local parser checks and authenticated endpoint checks against a copied workflow database passed. For the evidence write test a synthetic successful build row was inserted in the copied database; the actual build remains the operator's persisted local Maven execution. Run `mvn clean verify` locally for the complete regression suite. No credentials, generated database or test transcripts are packaged with this change.
