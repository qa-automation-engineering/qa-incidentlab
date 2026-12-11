# QA IncidentLab 1.0.0

Two Java 21 services, real PostgreSQL/Kafka experiments, four reproducible fault variants, six independent invariant checks and offline evidence verification.

The release gate requires 24 matrix trials, eight additional failure reproductions, 26 unit/component tests and a current dependency audit with zero known OSV findings. The exact source revision and results are recorded in RELEASE.json and report/acceptance.json. See the [full report](REPORT.md).

| Distribution | Contents |
| --- | --- |
| source | Maven source, tests, scripts, documentation and accepted evidence |
| local-lite | Standalone incidentlab.jar, offline verification scripts and accepted evidence |
| full | Complete source, executable transfer/projection/CLI JARs and accepted evidence |
| evidence | All 32 raw packages, HTML/JSON reports and offline verifiers |

Every ZIP has an internal SHA256SUMS; the release also includes an outer SHA256SUMS and release-manifest.json. LOCAL-LITE needs Java 21 and Python 3, with no Maven, Docker or internet access. New FULL-E2E trials need Java 21, Maven, Python 3 and Docker.

The defined 1.0 scope is frozen after final acceptance.
