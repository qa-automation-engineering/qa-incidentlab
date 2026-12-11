# Mandatory release criteria

Every row is mandatory. A failed or unverified row blocks final acceptance. The v1.0.0 release manifest and matching Actions run contain the technical results; public visibility and published assets are checked after publication.

| # | Criterion | Acceptance evidence |
| --- | --- | --- |
| 1 | Two working Java services | Both started in every real E2E trial; successful HTTP and Kafka processing |
| 2 | Real PostgreSQL and Kafka | Testcontainers PostgreSQL 16 and Kafka; raw JDBC snapshots and broker records |
| 3 | Four executed scenarios | HTTP duplicate, Kafka duplicate, response loss after COMMIT, concurrent debits |
| 4 | Six independent invariants | Java findings independently recalculated by Python from raw facts |
| 5 | Four reproducible faulty variants | Each detected in the matrix and repeated separately |
| 6 | Eight expected combinations | Exact pair counts and required PASS/FAIL findings |
| 7 | Repeated regression | Three independently executed matrix jobs: 24 trials |
| 8 | Confirmed fault injection | Per-run mechanism and confirmation; SC-03 requires observed COMMIT and transport failure |
| 9 | Evidence Collector | Complete hashed raw-fact packages, revision and commands |
| 10 | Failure Reproducer | Four public commands, each with two additional real trials |
| 11 | Autonomous LOCAL-LITE | Standalone Java JAR and Python offline evidence verifiers |
| 12 | FULL-E2E in GitHub Actions | Three matrix jobs, reproduction job, dependency gate and packaging |
| 13 | No blocking security findings | Current exact-revision OSV report with zero findings; loopback and explicit fault opt-in |
| 14 | Accurate documentation | API, configuration, quick start, constraints and report match source |
| 15 | Clean public repository | Reviewed source, MIT license, no generated build output or private working material |
| 16 | Published verified release | v1.0.0 tag, source/lite/full/evidence assets and verified SHA-256 manifests |

The [acceptance report](REPORT.md) explains the verification and its limits. `scripts/build-release.py` refuses a final version without all 32 independent packages and a passing dependency report for the exact source revision. Publication alone cannot substitute for these checks.
