package engineering.incidentlab.core;
import java.time.Instant;
import java.util.*;
/** Standard evidence envelope; INCONCLUSIVE explicitly supported. */
public record Evidence(String runId,String scenario,String variant,long seed,String revision,Instant timestamp,InvariantChecker.Verdict verdict,Map<String,String> artifacts) {
 public Evidence { artifacts=Map.copyOf(artifacts); }
}
