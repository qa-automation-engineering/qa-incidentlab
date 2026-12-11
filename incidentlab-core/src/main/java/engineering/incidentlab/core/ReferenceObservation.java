package engineering.incidentlab.core;
import java.util.*;
/** Synthetic offline checker examples are NOT full distributed end-to-end experiments. */
public final class ReferenceObservation {
 private ReferenceObservation(){}
 public static Observation sample(Scenario scenario,boolean faulty){
  var initial=Map.of("ACCOUNT-A",100000L,"ACCOUNT-B",0L);
  var finalBalances=faulty&&scenario==Scenario.SC_04_CONCURRENT_DEBITS?Map.of("ACCOUNT-A",-2000L,"ACCOUNT-B",102000L):Map.of("ACCOUNT-A",98000L,"ACCOUNT-B",2000L);
  var ledger=List.of(new Observation.LedgerLine("T-1","ACCOUNT-A",-2000L),new Observation.LedgerLine("T-1","ACCOUNT-B",2000L));
  var calls=new ArrayList<Observation.TransferCall>();calls.add(new Observation.TransferCall("idem-1","sha-1","T-1",true));
  if(faulty&&(scenario==Scenario.SC_01_HTTP_RETRY||scenario==Scenario.SC_03_LOST_RESPONSE))calls.add(new Observation.TransferCall("idem-1","sha-1","T-2",true));
  else calls.add(new Observation.TransferCall("idem-1","sha-1","T-1",true));
  var events=List.of(new Observation.AppliedEvent("evt-1",faulty&&scenario==Scenario.SC_02_KAFKA_DUPLICATE?2:1));
  return new Observation(initial,finalBalances,ledger,calls,events,finalBalances,true,true);
 }
}
