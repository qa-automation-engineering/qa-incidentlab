package engineering.incidentlab.transfer;
import com.fasterxml.jackson.databind.ObjectMapper;
import engineering.incidentlab.core.TransferEvent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
@Service
public class TransferBank {
 private final JdbcTemplate db;private final TransactionTemplate tx;private final ObjectMapper json;
 private final String variant;private final boolean labEnabled;
 private final java.util.concurrent.CountDownLatch unsafeReaders=new java.util.concurrent.CountDownLatch(2);
 private final java.util.concurrent.atomic.AtomicInteger unsafeAdmissions=new java.util.concurrent.atomic.AtomicInteger();
 TransferBank(JdbcTemplate db,org.springframework.transaction.PlatformTransactionManager tm,ObjectMapper json,@Value("${incidentlab.fault-variant:correct}")String variant,@Value("${incidentlab.lab-enabled:false}")boolean labEnabled){
  this.db=db;this.tx=new TransactionTemplate(tm);this.json=json;this.variant=variant;this.labEnabled=labEnabled;
  if(!Set.of("correct","no-idempotency","lost-ack-retry","unsafe-concurrency").contains(variant))throw new IllegalArgumentException("Unknown transfer variant");
  if(!"correct".equals(variant)&&!labEnabled)throw new IllegalStateException("Faulty variants require an explicitly isolated lab");
 }
 public record Outcome(UUID transferId,boolean repeated){}
 public Outcome transfer(String key,TransferController.Request request){
  String hash;try{hash=digest(json.writeValueAsString(request));}catch(Exception e){throw new IllegalArgumentException("Invalid request",e);}
  return tx.execute(status->{
   // Advisory lock makes identical idempotency keys sequential even before any transfer row exists.
   db.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",(rs,row)->1,key);
   String persistedKey=(isFault("no-idempotency")||isFault("lost-ack-retry"))?key+"-"+UUID.randomUUID():key;
   var prior=db.query("SELECT transfer_id,request_hash FROM bank_transfer.transfers WHERE idempotency_key=?",(rs,n)->new String[]{rs.getString(1),rs.getString(2)},persistedKey);
   if(!prior.isEmpty()){
    if(!prior.getFirst()[1].equals(hash))throw new ResponseStatusException(HttpStatus.CONFLICT,"Idempotency key reused for different payload");
    return new Outcome(UUID.fromString(prior.getFirst()[0]),true);
   }
   String from=request.sourceAccountId(),to=request.targetAccountId();
   if(isFault("unsafe-concurrency")){
    // Deliberate TOCTOU fault: read without lock, then non-atomic balance validation.
    Long observed=balance(from);
    if(observed<request.amountMinorUnits())throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Insufficient funds");
    if(unsafeAdmissions.incrementAndGet()<=2){
     unsafeReaders.countDown();
     try{if(!unsafeReaders.await(15,java.util.concurrent.TimeUnit.SECONDS))throw new IllegalStateException("Lab concurrency barrier timed out");}
     catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}
    }
   }else{
    var ids=new ArrayList<>(List.of(from,to));Collections.sort(ids);
    for(String id:ids){var rows=db.query("SELECT balance_minor FROM bank_transfer.accounts WHERE account_id=? FOR UPDATE",(rs,n)->rs.getLong(1),id); if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Missing account: "+id);}
    if(balance(from)<request.amountMinorUnits())throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Insufficient funds");
   }
   UUID id=UUID.randomUUID();
   db.update("UPDATE bank_transfer.accounts SET balance_minor=balance_minor-?,version=version+1 WHERE account_id=?",request.amountMinorUnits(),from);
   db.update("UPDATE bank_transfer.accounts SET balance_minor=balance_minor+?,version=version+1 WHERE account_id=?",request.amountMinorUnits(),to);
   db.update("INSERT INTO bank_transfer.transfers(transfer_id,idempotency_key,request_hash,source_account,target_account,amount_minor,status) VALUES(?,?,?,?,?,?,?)",id,persistedKey,hash,from,to,request.amountMinorUnits(),"COMMITTED");
   db.update("INSERT INTO bank_transfer.ledger(transfer_id,account_id,delta_minor) VALUES(?,?,?),(?,?,?)",id,from,-request.amountMinorUnits(),id,to,request.amountMinorUnits());
   var event=new TransferEvent(UUID.randomUUID(),id,from,to,request.amountMinorUnits(),"RUB",key);
   try{db.update("INSERT INTO bank_transfer.outbox(event_id,transfer_id,payload) VALUES(?,?,?)",event.eventId(),id,json.writeValueAsString(event));}catch(Exception e){throw new IllegalStateException("Cannot write outbox atomically",e);}
   return new Outcome(id,false);
  });
 }
 private boolean isFault(String target){return labEnabled&&variant.equals(target);}
 public long balance(String account){var rows=db.query("SELECT balance_minor FROM bank_transfer.accounts WHERE account_id=?",(rs,n)->rs.getLong(1),account);if(rows.size()!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Account not found");return rows.getFirst();}
 public Map<String,Object> transferState(UUID id){var result=db.query("SELECT status FROM bank_transfer.transfers WHERE transfer_id=?",(rs,n)->rs.getString(1),id);if(result.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Unknown transfer");return Map.of("transferId",id,"status",result.getFirst());}
 private static String digest(String x){try{var b=MessageDigest.getInstance("SHA-256").digest(x.getBytes(StandardCharsets.UTF_8));return HexFormat.of().formatHex(b);}catch(Exception e){throw new IllegalStateException(e);}}
}
