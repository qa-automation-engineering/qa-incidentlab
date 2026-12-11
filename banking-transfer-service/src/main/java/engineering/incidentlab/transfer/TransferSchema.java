package engineering.incidentlab.transfer;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
@Configuration
public class TransferSchema {
 @Bean ApplicationRunner transferSchemaRunner(JdbcTemplate db){return args->{
  db.execute("CREATE SCHEMA IF NOT EXISTS bank_transfer");
  db.execute("CREATE TABLE IF NOT EXISTS bank_transfer.accounts(account_id TEXT PRIMARY KEY, balance_minor BIGINT NOT NULL CHECK(balance_minor >= -500000000), version BIGINT NOT NULL DEFAULT 0)");
  db.execute("CREATE TABLE IF NOT EXISTS bank_transfer.transfers(transfer_id UUID PRIMARY KEY, idempotency_key TEXT NOT NULL UNIQUE, request_hash TEXT NOT NULL, source_account TEXT NOT NULL, target_account TEXT NOT NULL, amount_minor BIGINT NOT NULL CHECK(amount_minor>0), status TEXT NOT NULL, created_at TIMESTAMPTZ NOT NULL DEFAULT now())");
  db.execute("CREATE TABLE IF NOT EXISTS bank_transfer.ledger(id BIGSERIAL PRIMARY KEY, transfer_id UUID NOT NULL REFERENCES bank_transfer.transfers(transfer_id), account_id TEXT NOT NULL, delta_minor BIGINT NOT NULL)");
  db.execute("CREATE TABLE IF NOT EXISTS bank_transfer.outbox(event_id UUID PRIMARY KEY, transfer_id UUID NOT NULL REFERENCES bank_transfer.transfers(transfer_id), payload TEXT NOT NULL, published_at TIMESTAMPTZ)");
 };}
}
