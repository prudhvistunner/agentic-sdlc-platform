# Planning diagnostics and compact greenfield recovery

> **Delivery update — 7 December 2026:** The final live plan V3 succeeded. No exact diagnostic was retrospectively available for the two older failures. The latest uploaded Surefire reports show 112 passing orchestrator tests. See [delivery evidence](DELIVERY_EVIDENCE.md). The original phase notes below describe implementation and earlier validation.

Invalid proposals remain rejected by the original strict JSON, coverage and dependency gates. Planning attempts now persist a nullable, server-defined `diagnosticCode` and expose it in the planning history. Previous attempts have no diagnostic because the rejected model response was not retained. No raw provider response or parser exception text is logged or stored by this change.

For an eligible greenfield retry, the prompt provides a compact six-task topology and the complete numbered criterion list for the testing task. The AI still supplies the actual proposal, task descriptions, architecture and decisions; no successful result is fabricated. The existing retry limit (plan versions 1–3) and fresh approval requirement are unchanged. The topology is guidance, not an additional validation requirement. If the last retry fails, stop and inspect the persisted diagnostic rather than bypassing the validation.

Run `mvn -pl orchestrator clean verify` locally before using the retry endpoint. The database schema gains one nullable column under the existing local H2 schema-update configuration.
