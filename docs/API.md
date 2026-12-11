# Reference backend API

- Transfer service: POST `/api/v1/transfers` with `Idempotency-Key` and JSON `{sourceAccountId,targetAccountId,amountMinorUnits,currency}`. Returns `transferId`, `status`; new `201`, retry same key and payload `200`, conflicting payload `409`, insufficient funds `422`.
- Transfer service: GET `/api/v1/transfers/{transferId}`, GET `/api/v1/accounts/{accountId}`.
- Projection service: GET `/api/v1/projections/accounts/{accountId}`.

Both services require a dedicated test PostgreSQL. The projection consumer receives real Kafka messages and deduplicates `eventId` within a transaction that updates projections.

Fault toggles require `incidentlab.lab-enabled=true`. Both services bind to loopback by default; faulty implementations belong in an isolated test environment. SC-03 uses a Toxiproxy downstream timeout followed by a connection cut after an independent JDBC COMMIT observation. SC-04 uses 100 HTTP workers; the unsafe-concurrency variant synchronizes its first two unlocked reads to make the race reproducible.

## Service configuration

Java 21 is required. Set `INCIDENTLAB_JDBC_URL`, `INCIDENTLAB_DB_USER`, `INCIDENTLAB_DB_PASSWORD` and `INCIDENTLAB_KAFKA_SERVERS` for dedicated test infrastructure. Each service creates its own schema. Kafka topic: `incidentlab-transfers`. HTTP ports default to 18091 (transfer) and 18092 (projection); override with `--server.port`. Use `INCIDENTLAB_BIND_ADDRESS` only when a different interface is required.

```sh
java -jar bin/banking-transfer-service.jar
java -jar bin/banking-projection-service.jar
```

The E2E runner starts and closes both services and all containers automatically, seeds accounts and collects evidence. No manual service setup is needed for `mvn -Pfull-e2e verify`.
