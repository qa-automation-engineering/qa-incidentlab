# Frozen QA IncidentLab 1.0 acceptance scope

- Two Java/Spring Boot business services, Transfer and Balance Projection.
- Real PostgreSQL 16 transactional bank transfers with idempotent API, outbox, Kafka projection, and separate schemas.
- SC-01 duplicate HTTP, SC-02 duplicate Kafka delivery, SC-03 lost HTTP response after COMMIT, SC-04 100 simultaneous debits.
- Six independent invariants: monetary conservation, idempotency, ledger atomicity, event deduplication, nonnegative balance, eventual projection consistency.
- Four controlled faulty implementations and a correct one; eight combinations, each reproducible with evidence and three repeated CI executions.
- PASS/FAIL/INCONCLUSIVE kept distinct; no synthetic replay counted as FULL-E2E.
- Evidence: run identifiers, HTTP traces, DB before/after, Kafka observations, fault confirmation, reproduction command, hashes and standalone report.
- Local-lite without Docker is required for autonomous offline checker and evidence verification; full acceptance requires real Testcontainers PostgreSQL and Kafka.
- Do not add product features outside this scope. Never claim success without actual E2E proof.
