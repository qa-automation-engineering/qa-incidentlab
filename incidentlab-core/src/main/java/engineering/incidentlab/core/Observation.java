package engineering.incidentlab.core;
import java.util.*;
/** Immutable, independently supplied facts. Never derive them from a self-reported test PASS. */
public record Observation(Map<String,Long> initialBalances, Map<String,Long> finalBalances, List<LedgerLine> ledger, List<TransferCall> calls, List<AppliedEvent> appliedEvents, Map<String,Long> projectedBalances, boolean settled, boolean allEvidencePresent) {
 public Observation { initialBalances=Map.copyOf(initialBalances);finalBalances=Map.copyOf(finalBalances);ledger=List.copyOf(ledger);calls=List.copyOf(calls);appliedEvents=List.copyOf(appliedEvents);projectedBalances=Map.copyOf(projectedBalances); }
 public record LedgerLine(String transferId,String accountId,long deltaMinorUnits) {}
 public record TransferCall(String key,String requestHash,String transferId,boolean committed) {}
 public record AppliedEvent(String eventId,int effectCount) {}
}
