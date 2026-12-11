package engineering.incidentlab.transfer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;
import java.time.Duration;
@Configuration @EnableScheduling class ScheduleConfig {}
@Component
class OutboxPublisher {
 private final JdbcTemplate db;private final KafkaTemplate<String,String> kafka;private final String topic;
 OutboxPublisher(JdbcTemplate db,KafkaTemplate<String,String> kafka,@Value("${incidentlab.kafka-topic:incidentlab-transfers}")String topic){this.db=db;this.kafka=kafka;this.topic=topic;}
 @Scheduled(fixedDelayString="${incidentlab.outbox-delay-ms:1000}")
 public void flush(){
  var rows=db.query("SELECT event_id::text,transfer_id::text,payload FROM bank_transfer.outbox WHERE published_at IS NULL ORDER BY event_id LIMIT 100",(rs,n)->new String[]{rs.getString(1),rs.getString(2),rs.getString(3)});
  for(var row:rows){
   try{ kafka.send(topic,row[1],row[2]).get(Duration.ofSeconds(5).toMillis(),java.util.concurrent.TimeUnit.MILLISECONDS);
    db.update("UPDATE bank_transfer.outbox SET published_at=now() WHERE event_id=?::uuid AND published_at IS NULL",row[0]);
   }catch(Exception e){break;} // Retain outbox entry; a retry may publish duplicate, consumer must deduplicate.
  }
 }
}
