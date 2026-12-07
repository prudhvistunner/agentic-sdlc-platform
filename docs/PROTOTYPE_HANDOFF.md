# Governed local prototype handoff

> **Delivery update — 7 December 2026:** Live approval succeeded; the exact reviewed ZIP was downloaded (31,120 bytes). The decision and fingerprint persisted, with prototype handoff true and full release false. See [delivery evidence](DELIVERY_EVIDENCE.md). The original phase notes below describe implementation and earlier validation.

This stage permits an explicit local operator decision about exporting the exact reviewed source snapshot. It does not deploy software, authorize production release, complete the SDLC workflow or retroactively mark the AI implementation tasks as executed. The workflow remains VALIDATING and full releaseAuthorized remains false.

## Admission and artifact lineage

Under the workflow's database write lock, validate the active requirement and plan versions, successful generation linked to the exact plan, immutable human plan approval and matching fingerprint, successful Maven result with no failures/errors/skips, and a matching passed verification run. All five verification nodes must exist exactly once, match the fixed dependency graph and have passed with evidence and valid timestamps. Recompute the source fingerprint from the persisted reviewed build snapshot. The review digest is SHA-256 over length-prefixed fields including workflow/version, plan fingerprint, generation/build/verification IDs, reviewed fingerprint, security probe hash, verification node JSON, build test count, and the stated limitations. A change invalidates the old review. Export reads only the saved reviewed snapshot, not mutable working-tree files or the original unreviewed generation. The temporary independent probe is not part of the reviewed source archive.

A decision is immutable and unique per workflow/requirement/plan. Approval requires explicit acceptance of prototype limitations. Rejection denies export; duplicate or stale decisions are rejected. This prototype uses a single local operator token, not multi-user identity or production RBAC. The API only protects its own handoff route, not source that is otherwise accessible locally or through the existing original-generation archive. Downloaded copies cannot be recalled. There is no deployment or runtime rollback in this stage.

## API

All routes under `/api/v1/workflows/{id}/handoff` require `X-Operator-Token` and return `Cache-Control: no-store` on success.

- `GET /review?verificationId=<uuid>`: exact candidate and digest, limitations, file manifest, current decision.
- `POST /`: JSON fields `buildId`, `verificationId`, `fingerprint`, `reviewDigest`, `decision` (`APPROVE` or `REJECT`), `rationale`, `acceptPrototypeLimitations` (true required for approval).
- `GET /archive?verificationId=<uuid>`: approved reviewed source ZIP; HTTP 409 if no current matching approval.
- `GET /`: immutable decision history, also exposed in the consolidated evidence report.

## Validation

New unit tests cover complete node evidence, missing/duplicate/failed nodes, dependency ordering and review digest boundaries. REST fixture checks should exercise unauthorized access, stale review, missing consent, archive before approval, approved archive SHA-256 manifest, duplicate decisions and report integration. Run `mvn -pl orchestrator clean verify` locally. Actual security and performance claims must come from the real application evidence, not a fixture. Full production release, comprehensive vulnerability assessment, runtime rollback, task-level implementation orchestration and three complete scenarios remain outstanding.
