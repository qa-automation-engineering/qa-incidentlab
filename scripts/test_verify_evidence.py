"""Component tests use synthetic temporary fixtures, never FULL-E2E acceptance evidence."""
import hashlib
import json
from pathlib import Path
import runpy
import tempfile
import unittest

VERIFY = runpy.run_path(str(Path(__file__).with_name("verify-evidence.py")))["verify"]
class EvidenceVerifierTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        self.addCleanup(self.temp.cleanup)
        accounts = [{"account_id": "A", "balance_minor": 9}, {"account_id": "B", "balance_minor": 1}]
        initial = [{"account_id": "A", "balance_minor": 10}, {"account_id": "B", "balance_minor": 0}]
        event = {"eventId": "event-1", "transferId": "T", "correlationId": "unit-key"}
        success = json.dumps({"transferId": "T", "status": "COMMITTED"})
        self.files = {
            "metadata.json": {"runId": "unit-fixture", "mode": "FULL-E2E", "scenario": "SC-01", "variant": "correct"},
            "fault.json": {"confirmed": True},
            "http.json": [{"key": "unit-key", "status": 201, "body": success},
                          {"key": "unit-key", "status": 200, "body": success}],
            "db-before.json": {"bank_transfer.accounts": initial},
            "db-after.json": {"bank_transfer.accounts": accounts, "bank_projection.balances": accounts,
                              "bank_transfer.transfers": [{"transfer_id": "T", "request_hash": "H", "status": "COMMITTED"}],
                              "bank_transfer.ledger": [{"transfer_id": "T", "account_id": "A", "delta_minor": -1},
                                                       {"transfer_id": "T", "account_id": "B", "delta_minor": 1}],
                              "bank_projection.processed_events": [{"event_id": "event-1", "effect_count": 1}],
                              "bank_transfer.outbox": [{"event_id": "event-1", "transfer_id": "T", "payload": json.dumps(event)}]},
            "kafka.json": [{"payload": json.dumps(event)}],
            "observation.json": {"initialBalances": {"A": 10, "B": 0}, "finalBalances": {"A": 9, "B": 1},
                                 "projectedBalances": {"A": 9, "B": 1}, "settled": True,
                                 "ledger": [{"transferId": "T", "accountId": "A", "deltaMinorUnits": -1},
                                            {"transferId": "T", "accountId": "B", "deltaMinorUnits": 1}],
                                 "calls": [{"key": "unit-key", "requestHash": "H", "transferId": "T", "committed": True}],
                                 "appliedEvents": [{"eventId": "event-1", "effectCount": 1}]} ,
            "verdict.json": {"status": "PASS", "findings": [
                {"invariant": name, "status": "PASS"} for name in
                ("INV_01_MONEY_CONSERVATION", "INV_02_IDEMPOTENCY", "INV_03_ATOMIC_LEDGER",
                 "INV_04_EVENT_DEDUP", "INV_05_NONNEGATIVE", "INV_06_EVENTUAL_PROJECTION")]},
        }
        self.save()
    def save(self):
        for name, value in self.files.items():
            (self.root / name).write_text(json.dumps(value), encoding="utf-8")
        (self.root / "report.md").write_text("Synthetic component fixture", encoding="utf-8")
        self.hashes()
    def hashes(self):
        lines = [hashlib.sha256(f.read_bytes()).hexdigest() + "  " + f.name
                 for f in sorted(self.root.iterdir()) if f.name != "SHA256SUMS"]
        (self.root / "SHA256SUMS").write_text("\n".join(lines) + "\n", encoding="utf-8")
    def test_valid_component_fixture(self):
        self.assertEqual(("unit-fixture", "PASS"), VERIFY(self.root))
    def test_tampered_artifact(self):
        (self.root / "http.json").write_text("[]", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "hash mismatch"):
            VERIFY(self.root)
    def test_missing_artifact(self):
        (self.root / "db-after.json").unlink()
        with self.assertRaisesRegex(ValueError, "Missing"):
            VERIFY(self.root)
    def test_unmanifested_artifact(self):
        (self.root / "extra.txt").write_text("unexpected", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "Unmanifested"):
            VERIFY(self.root)
    def test_path_traversal(self):
        with (self.root / "SHA256SUMS").open("a", encoding="utf-8") as f:
            f.write("0" * 64 + "  ../outside.txt\n")
        with self.assertRaisesRegex(ValueError, "Unsafe"):
            VERIFY(self.root)
    def test_unconfirmed_fault(self):
        self.files["fault.json"]["confirmed"] = False
        self.save()
        with self.assertRaisesRegex(ValueError, "not confirmed"):
            VERIFY(self.root)
    def test_inconsistent_raw_snapshot(self):
        self.files["observation.json"]["finalBalances"]["A"] = 8
        self.save()
        with self.assertRaisesRegex(ValueError, "raw database"):
            VERIFY(self.root)
    def test_missing_kafka_record(self):
        self.files["kafka.json"] = []
        self.save()
        with self.assertRaisesRegex(ValueError, "Kafka records"):
            VERIFY(self.root)
    def test_failed_run_cannot_be_accepted(self):
        (self.root / "failure.json").write_text('{"status":"INCONCLUSIVE"}', encoding="utf-8")
        self.hashes()
        with self.assertRaisesRegex(ValueError, "Run failed"):
            VERIFY(self.root)
    def test_duplicate_manifest_entry(self):
        lines = (self.root / "SHA256SUMS").read_text(encoding="utf-8").splitlines()
        (self.root / "SHA256SUMS").write_text("\n".join(lines + [lines[0]]), encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "duplicate"):
            VERIFY(self.root)
    def test_forged_ledger_observation(self):
        self.files["observation.json"]["ledger"][0]["deltaMinorUnits"] = -2
        self.save()
        with self.assertRaisesRegex(ValueError, "raw database facts: ledger"):
            VERIFY(self.root)
    def test_forged_event_count(self):
        self.files["observation.json"]["appliedEvents"][0]["effectCount"] = 2
        self.save()
        with self.assertRaisesRegex(ValueError, "raw database facts: appliedEvents"):
            VERIFY(self.root)
    def test_success_for_uncommitted_transfer(self):
        self.files["http.json"][0]["body"] = json.dumps({"transferId": "foreign", "status": "COMMITTED"})
        self.save()
        with self.assertRaisesRegex(ValueError, "HTTP success"):
            VERIFY(self.root)
    def test_rejected_requests_cannot_count_as_scenario_execution(self):
        for row in self.files["http.json"]:
            row["status"] = 422
        self.save()
        with self.assertRaisesRegex(ValueError, "retry scenario"):
            VERIFY(self.root)
    def test_kafka_payload_must_match_outbox(self):
        event = json.loads(self.files["kafka.json"][0]["payload"])
        event["correlationId"] = "foreign"
        self.files["kafka.json"][0]["payload"] = json.dumps(event)
        self.save()
        with self.assertRaisesRegex(ValueError, "Kafka payload differs"):
            VERIFY(self.root)

if __name__ == "__main__":
    unittest.main()
