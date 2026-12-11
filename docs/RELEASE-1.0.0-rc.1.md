# QA IncidentLab 1.0.0-rc.1

This is a release candidate. Final 1.0 acceptance is open.

The candidate contains the transfer and projection services, the invariant engine,
a standalone LOCAL-LITE CLI, the eight-case E2E matrix, failure reproduction commands
and offline evidence verification.

## Packages

- source: complete reviewed source, Maven build and tests.
- local-lite: executable incidentlab.jar, offline verification scripts, license and quick start.
- full: complete source plus executable transfer, projection and CLI JARs.

Java 21 is required. LOCAL-LITE runs without Maven, Docker or internet access.
Both backend services require dedicated PostgreSQL and Kafka instances.
FULL-E2E requires a Docker-capable runner and Maven dependencies.

## Validation

- Reactor compilation and executable packaging are checked during preparation.
- Eleven JUnit regression tests cover the six invariants, overflow and incomplete observations.
- Ten Python component tests validate evidence integrity and rejection behavior.
- Four correct and four defective synthetic checker examples are checked by LOCAL-LITE.
- Real distributed E2E acceptance has not passed: the available local environment has no Docker.
- No fault-injection result, CI badge or final 1.0 release is claimed.

## Verify

```sh
mvn -B -ntp package
mvn -B -ntp -Pfull-e2e verify
python scripts/verify-suite.py incidentlab-e2e/target/evidence --repeat 3
```

To repeat one real scenario:

```sh
python scripts/reproduce.py SC-03 lost-ack-retry --repeat 3
```

A successful matrix must contain all eight expected outcomes and their complete evidence packages.
Do not promote this candidate until every mandatory criterion has been independently confirmed.
