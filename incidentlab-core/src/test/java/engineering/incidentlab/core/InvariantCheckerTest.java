package engineering.incidentlab.core;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class InvariantCheckerTest {
 private final InvariantChecker checker=new InvariantChecker();
 private Observation base(){return ReferenceObservation.sample(Scenario.SC_01_HTTP_RETRY,false);}
 private Observation copy(Observation b,Map<String,Long> end,List<Observation.LedgerLine> ledger,
    List<Observation.TransferCall> calls,List<Observation.AppliedEvent> events,Map<String,Long> projected,
    boolean settled,boolean complete){
  return new Observation(b.initialBalances(),end,ledger,calls,events,projected,settled,complete);
 }
 private void fails(Observation o,Invariant invariant){
  var result=checker.check(o);
  assertEquals(InvariantChecker.Status.FAIL,result.status());
  assertEquals(InvariantChecker.Status.FAIL,result.findings().stream()
   .filter(x->x.invariant()==invariant).findFirst().orElseThrow().status());
 }
 @Test void allEightReferenceOutcomesAreStable(){
  for(int i=0;i<100;i++)for(var s:Scenario.values()){
   assertEquals(InvariantChecker.Status.PASS,checker.check(ReferenceObservation.sample(s,false)).status());
   assertEquals(InvariantChecker.Status.FAIL,checker.check(ReferenceObservation.sample(s,true)).status());
  }
 }
 @Test void detectsMoneyCreation(){
  var b=base();var end=Map.of("ACCOUNT-A",98001L,"ACCOUNT-B",2000L);
  fails(copy(b,end,b.ledger(),b.calls(),b.appliedEvents(),end,true,true),Invariant.INV_01_MONEY_CONSERVATION);
 }
 @Test void detectsDuplicateCommittedOperation(){
  var b=base();var calls=new ArrayList<>(b.calls());
  calls.add(new Observation.TransferCall("idem-1","sha-1","T-2",true));
  fails(copy(b,b.finalBalances(),b.ledger(),calls,b.appliedEvents(),b.projectedBalances(),true,true),Invariant.INV_02_IDEMPOTENCY);
 }
 @Test void detectsOneSidedLedger(){
  var b=base();
  fails(copy(b,b.finalBalances(),List.of(b.ledger().getFirst()),b.calls(),b.appliedEvents(),b.projectedBalances(),true,true),Invariant.INV_03_ATOMIC_LEDGER);
 }
 @Test void detectsBalancedLedgerThatDisagreesWithAccounts(){
  var b=base();var end=Map.of("ACCOUNT-A",97000L,"ACCOUNT-B",3000L);
  fails(copy(b,end,b.ledger(),b.calls(),b.appliedEvents(),end,true,true),Invariant.INV_03_ATOMIC_LEDGER);
 }
 @Test void detectsDuplicateEventEffects(){
  var b=base();
  fails(copy(b,b.finalBalances(),b.ledger(),b.calls(),List.of(new Observation.AppliedEvent("evt-1",2)),b.projectedBalances(),true,true),Invariant.INV_04_EVENT_DEDUP);
 }
 @Test void detectsOverdraftIndependently(){
  var b=base();var end=Map.of("ACCOUNT-A",-1L,"ACCOUNT-B",100001L);
  fails(copy(b,end,b.ledger(),b.calls(),b.appliedEvents(),end,true,true),Invariant.INV_05_NONNEGATIVE);
 }
 @Test void detectsStaleSettledProjection(){
  var b=base();
  fails(copy(b,b.finalBalances(),b.ledger(),b.calls(),b.appliedEvents(),b.initialBalances(),true,true),Invariant.INV_06_EVENTUAL_PROJECTION);
 }
 @Test void missingAccountIsInconclusive(){
  var b=base();
  assertEquals(InvariantChecker.Status.INCONCLUSIVE,checker.check(copy(b,Map.of("ACCOUNT-A",98000L),b.ledger(),b.calls(),b.appliedEvents(),b.projectedBalances(),true,true)).status());
 }
 @Test void incompleteAndUnsettledAreNotPass(){
  var b=base();
  assertEquals(InvariantChecker.Status.INCONCLUSIVE,checker.check(copy(b,b.finalBalances(),b.ledger(),b.calls(),b.appliedEvents(),b.projectedBalances(),true,false)).status());
  assertEquals(InvariantChecker.Status.INCONCLUSIVE,checker.check(copy(b,b.finalBalances(),b.ledger(),b.calls(),b.appliedEvents(),b.projectedBalances(),false,true)).status());
 }
 @Test void conservationCannotBeFooledByLongOverflow(){
  var end=Map.of("A",-1L,"B",-1L);
  fails(new Observation(Map.of("A",Long.MAX_VALUE,"B",Long.MAX_VALUE),end,List.of(),List.of(),List.of(),end,true,true),Invariant.INV_01_MONEY_CONSERVATION);
 }
}
