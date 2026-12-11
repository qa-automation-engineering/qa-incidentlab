package engineering.incidentlab.projection;
import org.springframework.web.bind.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController @RequestMapping("/api/v1/projections")
public class ProjectionController {
 private final JdbcTemplate db;ProjectionController(JdbcTemplate db){this.db=db;}
 @GetMapping("/accounts/{id}")public Map<String,Object> get(@PathVariable("id") String id){var x=db.query("SELECT balance_minor FROM bank_projection.balances WHERE account_id=?",(rs,n)->rs.getLong(1),id);if(x.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"No projection");return Map.of("accountId",id,"balanceMinorUnits",x.getFirst());}
 @GetMapping("/health")public Map<String,String> health(){return Map.of("status","up");}
}
