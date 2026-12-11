# QA IncidentLab 1.0 acceptance report

## Evidence and result interpretation

The release packager requires 32 independent, exact-revision FULL-E2E runs: all eight matrix combinations repeated three times (24 runs), plus the four defective variants repeated twice through `scripts/reproduce.py` (8 runs). Every run must pass offline integrity and raw-fact verification. Missing, inconsistent or inconclusive evidence blocks the release.

A correct implementation must pass all six invariants. A deliberately defective implementation must fail its designated invariant. Those expected FAIL findings make the acceptance test succeed; they are retained verbatim in the evidence.

The downloadable [v1.0.0 distributions](https://github.com/qa-automation-engineering/qa-incidentlab/releases/tag/v1.0.0) include `report/index.html`, `report/acceptance.json`, `report/security-audit.json` and all 32 evidence packages. `RELEASE.json` records the source revision, acceptance result and experiment counts. The matching [Actions run](https://github.com/qa-automation-engineering/qa-incidentlab/actions/workflows/ci.yml) supplies execution logs and independently downloadable artifacts. Use the revision in the release manifest to select the matching run.

## Matrix

| Scenario | Correct result | Defective variant and required finding | Matrix repeats |
| --- | --- | --- | --- |
| SC-01 | PASS | no-idempotency: INV_02 FAIL | 3 each |
| SC-02 | PASS | duplicate-event: INV_04 FAIL | 3 each |
| SC-03 | PASS | lost-ack-retry: INV_02 FAIL | 3 each |
| SC-04 | PASS | unsafe-concurrency: INV_05 FAIL | 3 each |

No random retry hides a failed trial. Each trial has a distinct run ID, dedicated schemas, fresh accounts and a complete manifest. Three matching repetitions establish regression consistency within this defined suite, not a statistical guarantee for arbitrary operating conditions.

## Six independent checks

| Invariant | Checked facts |
| --- | --- |
| INV_01 conservation | Exact integer sum of authoritative balances before and after |
| INV_02 idempotency | Original caller key, request hash and committed transfer identity |
| INV_03 atomicity | Balanced ledger entries and reconciliation with account deltas |
| INV_04 event deduplication | Exactly one effect for each processed event |
| INV_05 nonnegative balance | Every authoritative final account balance |
| INV_06 projection consistency | Settled projection balances equal authoritative balances |

The Java checker emits individual findings. A separate Python verifier recalculates those findings and cross-checks the observation against database snapshots, committed transfers, ledger lines, outbox payloads, Kafka records and HTTP outcomes. The verifier rejects empty, altered, incomplete and inconsistent packages. SHA-256 manifests provide integrity checks, not producer authentication.

## Fault mechanisms

- SC-01 sends two real requests with the same idempotency key and payload. The faulty implementation permits two commits.
- SC-02 publishes the same Kafka event three times and observes delivery/effect counters in PostgreSQL. The faulty consumer applies each delivery.
- SC-03 blocks downstream HTTP through Toxiproxy, confirms COMMIT independently through JDBC, cuts the connection and retries the original key.
- SC-04 releases 100 HTTP workers together. The faulty implementation synchronizes its first two unlocked reads, making overlapping debits reproducible.

In SC-03, the correct variant finishes with source/destination balances 99,000/1,000 minor units, one committed transfer and an HTTP 200 retry. The defective variant finishes with 98,000/2,000, two committed transfers and an HTTP 201 retry. The failed initial response is a real transport failure after a confirmed commit.

## Verify the published evidence

Extract the evidence or LOCAL-LITE distribution:

```sh
python verify-suite.py evidence/matrix --repeat 3
python verify-suite.py evidence/reproductions --repeat 2 --faults-only
python verify-evidence.py evidence/matrix/SC-03-correct-1-RUN_ID
```

Run IDs and exact paths are listed in `report/acceptance.json`. Each package contains `metadata.json`, `http.json`, before/after database snapshots, `kafka.json`, `fault.json`, `observation.json`, `verdict.json`, `report.md` and `SHA256SUMS`. See the actual manifest for authoritative filenames.

To regenerate from source with Java 21, Maven, Python 3 and Docker:

```sh
mvn -B -ntp -Pfull-e2e verify
python scripts/verify-suite.py incidentlab-e2e/target/evidence --repeat 3
python scripts/reproduce.py SC-03 lost-ack-retry --repeat 2
```

Run the reproducer in a fresh checkout/output directory when verifying a faults-only collection; the suite verifier rejects extra packages.

## Security and offline scope

The dependency gate queries OSV for the full Maven runtime and test inventory. Any non-withdrawn finding or incomplete audit blocks packaging. The report records package versions, revision and timestamp; final packaging requires a current audit with zero findings. Service listeners default to loopback, database passwords are supplied externally, and fault variants require an explicit lab flag. This is a dependency and code-configuration review, not a claim of comprehensive penetration testing or an audit of every container OS package.

Eleven JUnit tests cover invariant logic, including exact arithmetic and incomplete observations. Fifteen Python tests cover evidence verification. Eight LOCAL-LITE checker examples are synthetic and are excluded from the 32 distributed runs. LOCAL-LITE executes with Java 21 and verifies existing evidence with Python 3 without Maven, Docker or internet access.

Version 1.0 has a frozen scope. After all mandatory criteria and publication checks pass, feature development for 1.0 stops.
