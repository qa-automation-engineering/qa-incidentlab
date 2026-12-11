package engineering.incidentlab.core;
import java.util.*;
public final class SelfCheck {
 public static void main(String[] args){
  var checker=new InvariantChecker();
  for(var s:Scenario.values()){
   if(checker.check(ReferenceObservation.sample(s,false)).status()!=InvariantChecker.Status.PASS)throw new AssertionError("Expected PASS: "+s);
   if(checker.check(ReferenceObservation.sample(s,true)).status()!=InvariantChecker.Status.FAIL)throw new AssertionError("Expected FAIL: "+s);
  }
  var base=ReferenceObservation.sample(Scenario.SC_01_HTTP_RETRY,false);
  var incomplete=new Observation(base.initialBalances(),base.finalBalances(),base.ledger(),base.calls(),base.appliedEvents(),base.projectedBalances(),true,false);
  if(checker.check(incomplete).status()!=InvariantChecker.Status.INCONCLUSIVE)throw new AssertionError("Missing evidence labeled PASS");
  var unsettled=new Observation(base.initialBalances(),base.finalBalances(),base.ledger(),base.calls(),base.appliedEvents(),base.projectedBalances(),false,true);
  if(checker.check(unsettled).status()!=InvariantChecker.Status.INCONCLUSIVE)throw new AssertionError("Unsettled projection labeled PASS");
  System.out.println("CORE_SELF_CHECK_PASS: 4 good, 4 faulty, incomplete and unsettled");
 }
}
