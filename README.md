# QA IncidentLab — Distributed Systems Reliability Engineering Lab

**Java 21 · Transactional correctness · Controlled concurrency · Reproducible fault injection**

[Русский](README_RU.md) · [Release v1.0.0](https://github.com/qa-automation-engineering/qa-incidentlab/releases/tag/v1.0.0) · [Acceptance report](docs/REPORT.md) · [Verified CI](https://github.com/qa-automation-engineering/qa-incidentlab/actions/runs/48795711017)

[![Verification](https://github.com/qa-automation-engineering/qa-incidentlab/actions/workflows/ci.yml/badge.svg)](https://github.com/qa-automation-engineering/qa-incidentlab/actions/workflows/ci.yml)

IncidentLab runs two Java 21 backend services against real PostgreSQL and Kafka, injects four controlled failures and checks six invariants independently. It includes an eight-combination acceptance matrix, repeatable failure commands and evidence that can be verified offline.

![QA IncidentLab engineering portfolio card](docs/assets/incidentlab-portfolio.svg)

## Verified release evidence

| Measure | Result |
|---|---:|
| Real PostgreSQL/Kafka matrix experiments | 24/24 expected outcomes |
| Independent additional failure reproductions | 8/8 |
| Controlled defect mechanisms detected | 4/4 |
| Independent business invariants | 6 |
| Java and Python component tests | 26/26 |
| CI jobs | 7/7 |

Evidence is tied to release source revision [`9f957ba`](https://github.com/qa-automation-engineering/qa-incidentlab/commit/9f957bae1b75316ca94514818f26a79b76d0eff7). These are controlled synthetic banking experiments, not production incidents or a universal defect-detection rate. The release includes the full executable distribution, an offline verifier and raw evidence.

## Minimal run

Install Java 21, Maven, Python 3 and a Docker-compatible container engine, then run:

```sh
mvn -B -ntp -Pfull-e2e verify
python scripts/verify-suite.py incidentlab-e2e/target/evidence --repeat 3
```

The runner starts PostgreSQL, Kafka and both services, seeds fresh accounts and executes all eight combinations three times. Deliberately faulty variants must produce FAIL findings; the test suite succeeds when all outcomes match expectations.

For an offline check without Maven, Docker or network access, extract the LOCAL-LITE distribution from [Releases](https://github.com/qa-automation-engineering/qa-incidentlab/releases) and run `java -jar incidentlab.jar doctor`. From source, use `python scripts/local-lite.py`. LOCAL-LITE demo fixtures are explicitly synthetic; collected real evidence is verified with Python.

## A reproduced defect

SC-03 loses the HTTP response after PostgreSQL COMMIT and retries the same idempotency key. With an initial source balance of 100,000 minor units and a transfer of 1,000:

| Implementation | Final source / destination | Committed transfers | Retry |
| --- | --- | --- | --- |
| Correct | 99,000 / 1,000 | 1 | HTTP 200, original transfer |
| `lost-ack-retry` defect | 98,000 / 2,000 | 2 | HTTP 201, second transfer |

Toxiproxy blocks the downstream response; an independent JDBC query confirms COMMIT before the connection is cut. Raw HTTP, database and Kafka observations establish the result. Repeat it with:

```sh
python scripts/reproduce.py SC-03 correct --repeat 3
python scripts/reproduce.py SC-03 lost-ack-retry --repeat 3
```

## Architecture

```mermaid
flowchart TD
  Runner["Scenario runner"] --> Proxy["Toxiproxy: HTTP response loss"]
  Proxy --> Transfer["Java transfer service"]
  Transfer --> Bank["PostgreSQL: accounts, ledger, outbox"]
  Transfer --> Kafka["Kafka: outbox events"]
  Kafka --> Projection["Java projection service"]
  Projection --> Views["PostgreSQL: balances, processed events"]
  Bank --> Check["Independent evidence and six invariants"]
  Views --> Check
  Runner --> Check
```

## Acceptance matrix

| Scenario | Correct | Defective variant | Required finding |
| --- | --- | --- | --- |
| SC-01: duplicate HTTP request | PASS | `no-idempotency`: FAIL | Multiple transfers for one key |
| SC-02: duplicate Kafka event | PASS | `duplicate-event`: FAIL | Repeated projection effect |
| SC-03: response lost after COMMIT | PASS | `lost-ack-retry`: FAIL | Double debit on retry |
| SC-04: 100 concurrent debits | PASS | `unsafe-concurrency`: FAIL | Negative authoritative balance |

Six checks cover monetary conservation, idempotency, ledger atomicity, event deduplication, nonnegative balances and eventual projection consistency. Each evidence package contains HTTP outcomes, database snapshots, Kafka records, fault confirmation, observations, verdicts, a reproduction command and SHA-256 hashes. The Python verifier reconstructs findings from raw observations.

The [full acceptance report](docs/REPORT.md) explains the evidence and verification commands. Release evidence includes a standalone HTML report, 24 matrix experiments, eight additional failure reproductions and the dependency audit. [GitHub Actions](https://github.com/qa-automation-engineering/qa-incidentlab/actions/workflows/ci.yml) runs all gates before packaging.

## Limits

This reference bank is test infrastructure. Fault variants require an explicit lab flag, and services bind to loopback by default. FULL-E2E needs Docker and downloads dependencies/images on its first run. LOCAL-LITE checks fixtures and existing evidence; it does not simulate a real distributed deployment. The suite covers four defined failure mechanisms, not arbitrary outages or production throughput. Dependency findings describe the OSV inventory at the report timestamp.

[API and configuration](docs/API.md) · [Acceptance criteria](docs/VALIDATION.md) · [Frozen 1.0 scope](docs/SPEC.md) · [Release notes](docs/RELEASE-1.0.0.md) · [MIT license](LICENSE)
