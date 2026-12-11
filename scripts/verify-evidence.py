#!/usr/bin/env python3
"""Verify a collected FULL-E2E package locally, without Docker or external libraries."""
import argparse
import hashlib
import json
from pathlib import Path
import sys

REQUIRED = {"metadata.json", "http.json", "db-before.json", "db-after.json",
            "kafka.json", "fault.json", "observation.json", "verdict.json", "report.md"}

def verify(root):
    root = root.resolve()
    manifest = root / "SHA256SUMS"
    if not manifest.is_file():
        raise ValueError("Missing SHA256SUMS")
    entries = {}
    for line in manifest.read_text(encoding="utf-8").splitlines():
        digest, name = line.split("  ", 1)
        if name in entries or Path(name).name != name or name in {"", ".", ".."}:
            raise ValueError("Unsafe or duplicate manifest entry")
        if len(digest) != 64 or any(c not in "0123456789abcdef" for c in digest):
            raise ValueError("Invalid SHA-256")
        path = root / name
        if path.is_symlink() or not path.is_file() or path.parent.resolve() != root:
            raise ValueError("Missing or unsafe artifact: " + name)
        if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
            raise ValueError("Artifact hash mismatch: " + name)
        entries[name] = digest
    if not REQUIRED <= entries.keys():
        raise ValueError("Incomplete package: " + ", ".join(sorted(REQUIRED - entries.keys())))
    actual = {f.name for f in root.iterdir() if f.is_file() and f.name != "SHA256SUMS"}
    if actual != entries.keys():
        raise ValueError("Unmanifested artifact")
    if "failure.json" in entries:
        raise ValueError("Run failed before acceptance; inspect failure.json")
    read = lambda name: json.loads((root / name).read_text(encoding="utf-8"))
    metadata, fault, observation, verdict = [read(n) for n in
        ("metadata.json", "fault.json", "observation.json", "verdict.json")]
    if metadata.get("mode") != "FULL-E2E" or fault.get("confirmed") is not True:
        raise ValueError("Fault execution is not confirmed")
    before, after = read("db-before.json"), read("db-after.json")
    def balances(snapshot, table):
        return {r["account_id"]: r["balance_minor"] for r in snapshot[table]}
    if observation["initialBalances"] != balances(before, "bank_transfer.accounts"):
        raise ValueError("Initial observation differs from raw database snapshot")
    if observation["finalBalances"] != balances(after, "bank_transfer.accounts"):
        raise ValueError("Final observation differs from raw database snapshot")
    if observation["projectedBalances"] != balances(after, "bank_projection.balances"):
        raise ValueError("Projection observation differs from raw database snapshot")
    def canonical(rows):
        return sorted(json.dumps(row, sort_keys=True) for row in rows)
    raw_ledger = [{"transferId": r["transfer_id"], "accountId": r["account_id"],
                   "deltaMinorUnits": r["delta_minor"]} for r in after["bank_transfer.ledger"]]
    raw_events = [{"eventId": r["event_id"], "effectCount": r["effect_count"]}
                  for r in after["bank_projection.processed_events"]]
    transfers = {r["transfer_id"]: r for r in after["bank_transfer.transfers"]}
    raw_calls = []
    for row in after["bank_transfer.outbox"]:
        transfer = transfers[row["transfer_id"]]
        event = json.loads(row["payload"])
        raw_calls.append({"key": event["correlationId"], "requestHash": transfer["request_hash"],
                          "transferId": row["transfer_id"], "committed": transfer["status"] == "COMMITTED"})
    for name, actual_rows in [("ledger", raw_ledger), ("calls", raw_calls), ("appliedEvents", raw_events)]:
        if canonical(observation[name]) != canonical(actual_rows):
            raise ValueError("Observation differs from raw database facts: " + name)
    kafka = read("kafka.json")
    event_ids = {json.loads(r["payload"])["eventId"] for r in kafka}
    outbox_ids = {r["event_id"] for r in after["bank_transfer.outbox"]}
    if not outbox_ids or not outbox_ids <= event_ids:
        raise ValueError("Kafka records do not cover the committed outbox")
    for row in after["bank_transfer.outbox"]:
        expected_event = json.loads(row["payload"])
        messages = [json.loads(r["payload"]) for r in kafka
                    if json.loads(r["payload"])["eventId"] == row["event_id"]]
        if not messages or any(event != expected_event for event in messages):
            raise ValueError("Kafka payload differs from the committed outbox")
    http = read("http.json")
    if any(call["key"] not in {r["key"] for r in http} for call in raw_calls):
        raise ValueError("Committed operation has no corresponding HTTP attempt")
    for row in http:
        if row.get("status") in (200, 201):
            body = json.loads(row["body"])
            if body.get("transferId") not in transfers or body.get("status") != "COMMITTED":
                raise ValueError("HTTP success does not match a committed database operation")
    scenario = metadata["scenario"]
    variants = {"SC-01": ("no-idempotency", "INV_02_IDEMPOTENCY"),
                "SC-02": ("duplicate-event", "INV_04_EVENT_DEDUP"),
                "SC-03": ("lost-ack-retry", "INV_02_IDEMPOTENCY"),
                "SC-04": ("unsafe-concurrency", "INV_05_NONNEGATIVE")}
    if scenario not in variants or metadata["variant"] not in ("correct", variants[scenario][0]):
        raise ValueError("Unknown scenario/variant combination")
    if scenario == "SC-01" and (len(http) != 2 or http[0]["key"] != http[1]["key"]
                               or http[0].get("status") != 201
                               or http[1].get("status") != (200 if metadata["variant"] == "correct" else 201)):
        raise ValueError("HTTP retry scenario was not executed successfully")
    if scenario == "SC-02" and (len(http) != 1 or http[0].get("status") != 201):
        raise ValueError("Kafka scenario has no successful initial transfer")
    if scenario == "SC-03" and not any(r.get("transportFailure") and
                                         r.get("commitObservedBeforeCut") for r in http):
        raise ValueError("No lost response after observed COMMIT")
    if scenario == "SC-04" and len(http) != 100:
        raise ValueError("Expected 100 HTTP attempts")
    if scenario == "SC-04":
        admitted = sum(row.get("status") == 201 for row in http)
        if (metadata["variant"] == "correct" and admitted != 1) or admitted < 1:
            raise ValueError("Concurrent debit scenario did not spend the seeded balance")
    if scenario == "SC-02":
        ids = [json.loads(r["payload"])["eventId"] for r in kafka]
        if not any(ids.count(e) >= 3 for e in outbox_ids):
            raise ValueError("Duplicate Kafka delivery not captured")
    # Recompute all six invariants from the immutable observations.
    ledger = observation["ledger"]
    calls = observation["calls"]
    events = observation["appliedEvents"]
    committed = {r["transferId"] for r in calls if r["committed"]}
    groups, keys, payloads, deltas = {}, {}, {}, {}
    for call in calls:
        if call["committed"]:
            keys.setdefault(call["key"], set()).add(call["transferId"])
            payloads.setdefault(call["key"], set()).add(call["requestHash"])
    for row in ledger:
        groups.setdefault(row["transferId"], []).append(row)
        deltas[row["accountId"]] = deltas.get(row["accountId"], 0) + row["deltaMinorUnits"]
    atomic = groups.keys() == committed
    for rows in groups.values():
        atomic &= (len(rows) == 2 and sum(r["deltaMinorUnits"] for r in rows) == 0
                   and rows[0]["deltaMinorUnits"] != 0
                   and rows[0]["accountId"] != rows[1]["accountId"])
    atomic &= all(r["accountId"] in observation["initialBalances"] for r in ledger)
    atomic &= all(v + deltas.get(k, 0) == observation["finalBalances"].get(k)
                  for k, v in observation["initialBalances"].items())
    dedup = (len({r["eventId"] for r in events}) == len(events)
             and all(r["effectCount"] == 1 for r in events))
    findings = {f["invariant"]: f["status"] for f in verdict["findings"]}
    initial, final = observation["initialBalances"], observation["finalBalances"]
    if initial.keys() != final.keys():
        raise ValueError("Incomplete account set")
    expected = {
        "INV_01_MONEY_CONSERVATION": sum(initial.values()) == sum(final.values()),
        "INV_02_IDEMPOTENCY": all(len(v) == 1 for v in keys.values()) and all(len(v) == 1 for v in payloads.values()),
        "INV_03_ATOMIC_LEDGER": atomic,
        "INV_04_EVENT_DEDUP": dedup,
        "INV_05_NONNEGATIVE": all(v >= 0 for v in final.values()),
        "INV_06_EVENTUAL_PROJECTION": observation["settled"] and observation["projectedBalances"] == final,
    }
    if set(findings) != set(expected) or len(verdict["findings"]) != 6:
        raise ValueError("Expected six distinct invariant findings")
    for invariant, ok in expected.items():
        if findings.get(invariant) != ("PASS" if ok else "FAIL"):
            raise ValueError("Independent verification disagrees: " + invariant)
    expected_overall = "PASS" if metadata["variant"] == "correct" else "FAIL"
    if verdict["status"] != expected_overall:
        raise ValueError("Matrix outcome differs from expected " + expected_overall)
    if metadata["variant"] != "correct" and findings[variants[scenario][1]] != "FAIL":
        raise ValueError("Expected defect was not independently detected")
    return metadata["runId"], verdict["status"]

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", type=Path)
    args = parser.parse_args()
    try:
        run, verdict = verify(args.package)
    except (ValueError, KeyError, TypeError, OSError) as exc:
        print("EVIDENCE_INVALID:", exc, file=sys.stderr)
        return 1
    print("EVIDENCE_VERIFIED", run, "observed=" + verdict)
    print("Hashes verify integrity, not the identity or authenticity of the producer.")
    return 0

if __name__ == "__main__":
    sys.exit(main())
