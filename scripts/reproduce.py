#!/usr/bin/env python3
"""Repeat one real IncidentLab failure experiment; requires Java 21, Maven and Docker."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys

VARIANTS = {
    "SC-01": ("correct", "no-idempotency"),
    "SC-02": ("correct", "duplicate-event"),
    "SC-03": ("correct", "lost-ack-retry"),
    "SC-04": ("correct", "unsafe-concurrency"),
}
def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("scenario", choices=VARIANTS)
    parser.add_argument("variant")
    parser.add_argument("--repeat", type=int, default=3)
    parser.add_argument("--java-home", type=Path)
    args = parser.parse_args()
    if args.variant not in VARIANTS[args.scenario]:
        parser.error("Variant does not belong to this scenario")
    if not 1 <= args.repeat <= 100:
        parser.error("--repeat must be 1..100")
    env = os.environ.copy()
    if args.java_home:
        env["JAVA_HOME"] = str(args.java_home.resolve())
        env["PATH"] = str(args.java_home.resolve() / "bin") + os.pathsep + env["PATH"]
    mvn = shutil.which("mvn", path=env["PATH"])
    if not mvn:
        parser.error("Maven is not available on PATH")
    root = Path(__file__).resolve().parents[1]
    revision = subprocess.run(["git", "rev-parse", "HEAD"], cwd=root,
                              capture_output=True, text=True)
    command = [mvn, "-B", "-ntp", "-Pfull-e2e", "verify",
               "-Dincidentlab.scenario=" + args.scenario,
               "-Dincidentlab.variant=" + args.variant,
               "-Dincidentlab.repeat=" + str(args.repeat),
               "-Dincidentlab.revision=" + (revision.stdout.strip() or "unversioned")]
    print("Running real PostgreSQL, Kafka, Java services and fault injection.", flush=True)
    return subprocess.call(command, cwd=root, env=env)

if __name__ == "__main__":
    sys.exit(main())
