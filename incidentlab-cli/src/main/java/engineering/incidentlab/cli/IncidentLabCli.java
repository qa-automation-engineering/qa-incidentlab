package engineering.incidentlab.cli;
import engineering.incidentlab.core.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
/** Local-lite only: no Docker/DB/Kafka, never labels replay fixtures as real fault injection. */
public final class IncidentLabCli {
 public static void main(String[] args) throws Exception {
  if(args.length==0){usage();System.exit(2);}
  switch(args[0]){
   case "doctor" -> System.out.println("LOCAL-LITE OK; FULL-E2E requires Docker, PostgreSQL, Kafka and authorized runner");
   case "list" -> {for(var s:Scenario.values())System.out.println(s.id()+" "+s.description());}
   case "verify-demo" -> {
    if(args.length<3){usage();System.exit(2);}
    var s=Scenario.parse(args[1]);boolean faulty=switch(args[2]){case "good"->false;case "faulty"->true;default->throw new IllegalArgumentException("Choose good/faulty");};
    var result=new InvariantChecker().check(ReferenceObservation.sample(s,faulty));
    System.out.println("MODE=OFFLINE_SYNTHETIC_REPLAY; NOT_DISTRIBUTED_E2E");
    for(var f:result.findings())System.out.println(f.invariant()+" "+f.status()+" "+f.message());
    System.out.println("VERDICT="+result.status());
    if(args.length>=4){Path dest=Path.of(args[3]);Files.writeString(dest,"QA IncidentLab offline synthetic replay\nScenario="+s.id()+"\nVariant="+args[2]+"\nVerdict="+result.status()+"\nTimestamp="+Instant.now()+"\n",StandardCharsets.UTF_8);}
    if(faulty&&result.status()!=InvariantChecker.Status.FAIL)System.exit(1);
   }
   default -> {usage();System.exit(2);}
  }
 }
 private static void usage(){System.out.println("Usage: doctor | list | verify-demo SC-01|SC-02|SC-03|SC-04 good|faulty [report.txt]");}
}
