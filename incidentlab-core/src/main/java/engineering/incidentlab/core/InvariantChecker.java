package engineering.incidentlab.core;

import java.math.BigInteger;
import java.util.*;
import java.util.stream.Collectors;

/** Checks independent observations. Missing facts never establish a successful run. */
public final class InvariantChecker {
 public enum Status { PASS, FAIL, INCONCLUSIVE }
 public record Finding(Invariant invariant, Status status, String message) {}
 public record Verdict(Status status, List<Finding> findings) {
  public Verdict { findings = List.copyOf(findings); }
 }
 private static Finding finding(Invariant id, boolean ok, String message) {
  return new Finding(id, ok ? Status.PASS : Status.FAIL, message);
 }
 private static BigInteger sum(Collection<Long> values) {
  return values.stream().map(BigInteger::valueOf).reduce(BigInteger.ZERO, BigInteger::add);
 }
 public Verdict check(Observation o) {
  List<Finding> findings = new ArrayList<>();
  if (!o.allEvidencePresent() || !o.initialBalances().keySet().equals(o.finalBalances().keySet())) {
   for (var id : Invariant.values())
    findings.add(new Finding(id, Status.INCONCLUSIVE, "Required account snapshots or evidence missing"));
   return new Verdict(Status.INCONCLUSIVE, findings);
  }
  BigInteger initial = sum(o.initialBalances().values()), terminal = sum(o.finalBalances().values());
  findings.add(finding(Invariant.INV_01_MONEY_CONSERVATION, initial.equals(terminal),
    "Initial=" + initial + ", final=" + terminal));

  Map<String, Set<String>> byKey = new HashMap<>(), byRequest = new HashMap<>();
  Set<String> committed = new HashSet<>();
  for (var call : o.calls()) if (call.committed()) {
   committed.add(call.transferId());
   byKey.computeIfAbsent(call.key(), k -> new HashSet<>()).add(call.transferId());
   byRequest.computeIfAbsent(call.key(), k -> new HashSet<>()).add(call.requestHash());
  }
  boolean unique = byKey.values().stream().allMatch(s -> s.size() == 1)
    && byRequest.values().stream().allMatch(s -> s.size() == 1);
  findings.add(finding(Invariant.INV_02_IDEMPOTENCY, unique,
    "Committed outcomes and payloads must be unique for each idempotency key"));

  var grouped = o.ledger().stream().collect(Collectors.groupingBy(Observation.LedgerLine::transferId));
  boolean atomic = grouped.keySet().equals(committed);
  Map<String, BigInteger> deltas = new HashMap<>();
  for (var lines : grouped.values()) {
   atomic &= lines.size() == 2;
   if (lines.size() == 2) {
    var a = lines.get(0); var b = lines.get(1);
    atomic &= a.deltaMinorUnits() != 0
      && BigInteger.valueOf(a.deltaMinorUnits()).add(BigInteger.valueOf(b.deltaMinorUnits())).signum() == 0
      && !a.accountId().equals(b.accountId());
   }
   for (var line : lines) {
    atomic &= o.initialBalances().containsKey(line.accountId());
    deltas.merge(line.accountId(), BigInteger.valueOf(line.deltaMinorUnits()), BigInteger::add);
   }
  }
  for (var account : o.initialBalances().keySet()) {
   BigInteger expected = BigInteger.valueOf(o.initialBalances().get(account))
     .add(deltas.getOrDefault(account, BigInteger.ZERO));
   atomic &= expected.equals(BigInteger.valueOf(o.finalBalances().get(account)));
  }
  findings.add(finding(Invariant.INV_03_ATOMIC_LEDGER, atomic,
    "Every committed transfer has one debit and one credit; ledger reconciles to account snapshots"));

  boolean events = o.appliedEvents().stream().allMatch(e -> e.effectCount() == 1)
    && o.appliedEvents().stream().map(Observation.AppliedEvent::eventId).distinct().count() == o.appliedEvents().size();
  findings.add(finding(Invariant.INV_04_EVENT_DEDUP, events,
    "Each observed eventId produces exactly one projection effect"));
  findings.add(finding(Invariant.INV_05_NONNEGATIVE,
    o.finalBalances().values().stream().allMatch(v -> v >= 0), "No negative authoritative balances"));
  Status projection = !o.settled() ? Status.INCONCLUSIVE
    : o.projectedBalances().equals(o.finalBalances()) ? Status.PASS : Status.FAIL;
  findings.add(new Finding(Invariant.INV_06_EVENTUAL_PROJECTION, projection,
    "Compare projections after the processing barrier"));
  Status overall = findings.stream().anyMatch(x -> x.status() == Status.FAIL) ? Status.FAIL
    : findings.stream().anyMatch(x -> x.status() == Status.INCONCLUSIVE) ? Status.INCONCLUSIVE : Status.PASS;
  return new Verdict(overall, findings);
 }
}
