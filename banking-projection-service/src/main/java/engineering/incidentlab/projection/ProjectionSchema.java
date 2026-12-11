package engineering.incidentlab.projection;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
@Configuration
public class ProjectionSchema {
 @Bean ApplicationRunner projectionSchemaRunner(JdbcTemplate db){return args->{
  db.execute("CREATE SCHEMA IF NOT EXISTS bank_projection");
  db.execute("CREATE TABLE IF NOT EXISTS bank_projection.balances(account_id TEXT PRIMARY KEY, balance_minor BIGINT NOT NULL)");
  db.execute("CREATE TABLE IF NOT EXISTS bank_projection.processed_events(event_id UUID PRIMARY KEY, transfer_id UUID NOT NULL, processed_at TIMESTAMPTZ NOT NULL DEFAULT now())");
  db.execute("ALTER TABLE bank_projection.processed_events ADD COLUMN IF NOT EXISTS delivery_count INTEGER NOT NULL DEFAULT 1");
  db.execute("ALTER TABLE bank_projection.processed_events ADD COLUMN IF NOT EXISTS effect_count INTEGER NOT NULL DEFAULT 1");
 };}
}
