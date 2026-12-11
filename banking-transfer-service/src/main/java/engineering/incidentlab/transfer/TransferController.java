package engineering.incidentlab.transfer;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1")
public class TransferController {
 private final TransferBank bank;
 TransferController(TransferBank bank){this.bank=bank;}
 public record Request(String sourceAccountId,String targetAccountId,long amountMinorUnits,String currency){}
 @PostMapping("/transfers")
 public ResponseEntity<Map<String,Object>> create(@RequestHeader(value="Idempotency-Key",required=false) String key,@RequestBody Request body){
  if(key==null||key.isBlank()||key.length()>128||body==null||body.sourceAccountId()==null||body.targetAccountId()==null||body.sourceAccountId().equals(body.targetAccountId())||body.amountMinorUnits()<=0||!"RUB".equals(body.currency()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid transfer request");
  var x=bank.transfer(key,body);
  return ResponseEntity.status(x.repeated()?HttpStatus.OK:HttpStatus.CREATED).body(Map.of("transferId",x.transferId().toString(),"status","COMMITTED"));
 }
 @GetMapping("/transfers/{id}") public Map<String,Object> get(@PathVariable("id") UUID id){return bank.transferState(id);}
 @GetMapping("/accounts/{id}") public Map<String,Object> balance(@PathVariable("id") String id){return Map.of("accountId",id,"balanceMinorUnits",bank.balance(id));}
 @GetMapping("/health")public Map<String,String> health(){return Map.of("status","up");}
}
