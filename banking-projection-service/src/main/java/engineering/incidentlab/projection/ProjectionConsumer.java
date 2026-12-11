package engineering.incidentlab.projection;
import com.fasterxml.jackson.databind.ObjectMapper;
import engineering.incidentlab.core.TransferEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
@Component
public class ProjectionConsumer {
 private final JdbcTemplate db;private final TransactionTemplate tx;private final ObjectMapper json;
 private final boolean faulty;
 ProjectionConsumer(JdbcTemplate db,org.springframework.transaction.PlatformTransactionManager tm,ObjectMapper json,@Value("${incidentlab.fault-variant:correct}") String variant,@Value("${incidentlab.lab-enabled:false}") boolean lab){
  this.db=db;this.tx=new TransactionTemplate(tm);this.json=json;this.faulty=lab&&"duplicate-event".equals(variant);
  if(!"correct".equals(variant)&&!lab)throw new IllegalStateException("Fault variants require a dedicated lab");
 }
 @KafkaListener(topics="${incidentlab.kafka-topic:incidentlab-transfers}")
 public void consume(String text){
  try{var event=json.readValue(text,TransferEvent.class);apply(event);}catch(Exception e){throw new IllegalStateException("Cannot process transfer event",e);}
 }
 public void apply(TransferEvent e){
  tx.executeWithoutResult(status->{
   int inserted=db.update("INSERT INTO bank_projection.processed_events(event_id,transfer_id) VALUES(?,?) ON CONFLICT DO NOTHING",e.eventId(),e.transferId());
   if(inserted==0){
    db.update("UPDATE bank_projection.processed_events SET delivery_count=delivery_count+1,effect_count=effect_count+? WHERE event_id=?",faulty?1:0,e.eventId());
    if(!faulty)return;
   }
   db.update("INSERT INTO bank_projection.balances(account_id,balance_minor) VALUES(?,?) ON CONFLICT(account_id) DO UPDATE SET balance_minor=bank_projection.balances.balance_minor+EXCLUDED.balance_minor",e.sourceAccountId(),-e.amountMinorUnits());
   db.update("INSERT INTO bank_projection.balances(account_id,balance_minor) VALUES(?,?) ON CONFLICT(account_id) DO UPDATE SET balance_minor=bank_projection.balances.balance_minor+EXCLUDED.balance_minor",e.targetAccountId(),e.amountMinorUnits());
  });
 }
}
