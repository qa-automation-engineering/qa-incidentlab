# Validation status

Recorded 11 December 2026. Version 1.0 is not accepted.

| Check | Evidence | Result |
| --- | --- | --- |
| Java 21 reactor compilation | Six modules, Maven test build | PASS |
| Invariant regression | 11 JUnit tests, including 800 reference outcome checks | PASS |
| Offline core self-check | Four correct and four defective synthetic examples; missing/unsettled observations | PASS |
| Evidence verifier component checks | 10 Python tests, including altered, missing and unsafe artifacts | PASS |
| Empty matrix rejection | Missing eight packages produces nonzero exit | PASS |
| Real PostgreSQL/Kafka execution | Attempted; Testcontainers stopped before containers started: no valid Docker environment | NOT VERIFIED |
| Real response loss after COMMIT | Toxiproxy/JDBC mechanism implemented | NOT VERIFIED |
| Eight matrix outcomes | Tests implemented; no accepted real evidence packages | NOT VERIFIED |
| Repeated FULL-E2E | Three CI jobs configured | NOT VERIFIED |
| Failure reproducer | Command implemented, help validated; real rerun pending | PARTIAL |
| Public repository and CI results | No accessible published repository identified | NOT VERIFIED |
| Security acceptance | Final dependency review and isolated execution still required | NOT VERIFIED |
| Release candidate packaging | 1.0.0-rc.1 executable services and standalone CLI built; CLI smoke passed | PASS |
| Final release | No accepted 1.0 release published | NOT DONE |

The six invariant checks now reconcile ledger deltas with account snapshots and use exact
integer totals. Synthetic unit fixtures remain component tests, not evidence that an injected
fault occurred in the distributed services.

The next acceptance step is an actual FULL-E2E run on a Docker-capable runner, followed by
inspection of all collected packages. A failed or incomplete run must remain unaccepted.
