# QA IncidentLab 1.0.0-rc.1

Distributed backend reliability testing with Java, Kafka, PostgreSQL and reproducible fault injection.

**Release candidate: final 1.0 acceptance is open.** Unit tests and compilation have passed locally.
The real E2E matrix is implemented; no successful container run or published release is claimed.

IncidentLab exercises a transactional transfer service and a Kafka balance projection service.
It checks conservation, idempotency, ledger atomicity, event deduplication, nonnegative balances
and eventual projection consistency against independently collected observations.

```mermaid
flowchart TD
  Test["Scenario runner"] --> Transfer["Java transfer service"]
  Test --> Proxy["Toxiproxy"]
  Proxy --> Transfer
  Transfer --> Bank["PostgreSQL: accounts, ledger, outbox"]
  Bank --> Publisher["Outbox publisher"]
  Publisher --> Kafka["Kafka"]
  Kafka --> Projection["Java projection service"]
  Projection --> Views["PostgreSQL: projections, processed events"]
  Bank --> Evidence["Evidence collector and invariant checker"]
  Views --> Evidence
  Test --> Evidence
```

## Run

Java 21, Maven and Docker are required for real experiments:

```sh
mvn -B -ntp test
mvn -B -ntp -Pfull-e2e verify
python scripts/verify-suite.py incidentlab-e2e/target/evidence --repeat 3
```

A specific failure can be repeated independently:

```sh
python scripts/reproduce.py SC-03 lost-ack-retry --repeat 3
```

Docker-free local-lite checks:

```sh
python scripts/local-lite.py
python scripts/verify-evidence.py path/to/evidence-package
```

The smoke examples are explicitly synthetic checker fixtures. They are never counted as
distributed experiments. Evidence verification needs only Python 3 and a previously collected package.

## Detected checker defect

The original conservation check summed balances in signed 64-bit arithmetic. Two initial
Long.MAX_VALUE balances and two final -1 balances both wrapped to a total of -2, incorrectly
passing that invariant. Totals now use exact integers, and an executed regression test
requires INV_01 to reject this observation. This is a checker regression case; distributed
fault results are still awaiting real execution.

## Acceptance matrix

| Scenario | Correct variant | Defective variant | Expected defect |
| --- | --- | --- | --- |
| SC-01: repeated HTTP request | PASS | no-idempotency: FAIL | Multiple committed transfers for one key |
| SC-02: duplicate Kafka event | PASS | duplicate-event: FAIL | Event affects projection more than once |
| SC-03: response lost after COMMIT | PASS | lost-ack-retry: FAIL | Retry repeats a committed transfer |
| SC-04: 100 concurrent debits | PASS | unsafe-concurrency: FAIL | Authoritative balance becomes negative |

SC-03 blocks downstream traffic with Toxiproxy, observes COMMIT through PostgreSQL, cuts
the connection and retries the original key. A green matrix means the correct implementation
passed and every deliberate defect was detected.

Each run collects HTTP outcomes, before/after database snapshots, Kafka records, a confirmed
fault mechanism, observations, six invariant findings, a reproduction command and SHA-256 hashes.
See [API](docs/API.md), [frozen scope](docs/SPEC.md), [validation status](docs/VALIDATION.md)
and [release candidate notes](docs/RELEASE-1.0.0-rc.1.md).

## Limits

This is a dedicated test bank, not a production banking implementation. Enable faulty variants
only in an isolated lab. LOCAL-LITE cannot establish real network or database behavior.
Full E2E execution, repeated CI evidence, security acceptance and the 1.0 release remain unverified.
There is no published real-defect report yet. Workflow source is not proof of a successful CI run.

License: [MIT](LICENSE).
