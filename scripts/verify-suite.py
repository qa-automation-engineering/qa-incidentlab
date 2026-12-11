#!/usr/bin/env python3
"""Reject incomplete or unstable acceptance matrices; verify every evidence package."""
import argparse
from collections import Counter
import json
from pathlib import Path
import runpy
import sys

EXPECTED = {
    ("SC-01", "correct"), ("SC-01", "no-idempotency"),
    ("SC-02", "correct"), ("SC-02", "duplicate-event"),
    ("SC-03", "correct"), ("SC-03", "lost-ack-retry"),
    ("SC-04", "correct"), ("SC-04", "unsafe-concurrency"),
}
def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    parser.add_argument("--repeat", type=int, default=3)
    parser.add_argument("--faults-only", action="store_true", help="Verify explicit failure-reproducer runs")
    parser.add_argument("--recursive", action="store_true", help="Read nested CI artifact layouts")
    args = parser.parse_args()
    verify = runpy.run_path(str(Path(__file__).with_name("verify-evidence.py")))["verify"]
    counts = Counter()
    runs = set()
    expected = {pair for pair in EXPECTED if pair[1] != "correct"} if args.faults_only else EXPECTED
    try:
        if args.repeat < 1:
            raise ValueError("Repeat count must be positive")
        manifests = sorted(args.directory.rglob("SHA256SUMS") if args.recursive else args.directory.glob("*/SHA256SUMS"))
        if len(manifests) != len(expected) * args.repeat:
            raise ValueError("Expected exactly " + str(len(expected) * args.repeat) + " complete packages")
        for manifest in manifests:
            run, verdict = verify(manifest.parent)
            if run in runs:
                raise ValueError("Duplicate run identifier")
            runs.add(run)
            metadata = json.loads((manifest.parent / "metadata.json").read_text(encoding="utf-8"))
            pair = metadata["scenario"], metadata["variant"]
            if pair not in expected:
                raise ValueError("Unexpected matrix combination")
            counts[pair] += 1
        if set(counts) != expected or any(n != args.repeat for n in counts.values()):
            raise ValueError("Missing or repeated matrix combination")
    except (ValueError, KeyError, TypeError, OSError) as exc:
        print("MATRIX_INVALID:", exc, file=sys.stderr)
        return 1
    print("MATRIX_VERIFIED:", len(expected), "combinations x", args.repeat, "repeat(s)")
    return 0

if __name__ == "__main__":
    sys.exit(main())
