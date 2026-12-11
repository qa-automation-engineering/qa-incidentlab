# Reference backend API

- Transfer service: POST `/api/v1/transfers` with `Idempotency-Key` and JSON `{sourceAccountId,targetAccountId,amountMinorUnits,currency}`. Returns `transferId`, `status`; new `201`, retry same key and payload `200`, conflicting payload `409`, insufficient funds `422`.
- Transfer service: GET `/api/v1/transfers/{transferId}`, GET `/api/v1/accounts/{accountId}`.
- Projection service: GET `/api/v1/projections/accounts/{accountId}`.

Both services require a dedicated test PostgreSQL. The projection consumer receives real Kafka messages and deduplicates `eventId` within a transaction that updates projections.

**Important:** fault toggles require `incidentlab.lab-enabled=true` and must never be enabled in a production deployment. SC-03 is exercised by a Toxiproxy downstream timeout followed by a connection cut after an independent JDBC COMMIT observation. SC-04 uses 100 HTTP workers; the isolated unsafe-concurrency variant synchronizes its first two unlocked reads. These mechanisms compile but real E2E execution is not yet accepted.
