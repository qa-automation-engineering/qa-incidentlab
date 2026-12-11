#!/usr/bin/env python3
"""Autonomous Java checker smoke test; synthetic fixtures, no DB/Kafka/Docker claims."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-home", type=Path)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    home = args.java_home or (Path(os.environ["JAVA_HOME"]) if os.environ.get("JAVA_HOME") else None)
    suffix = ".exe" if os.name == "nt" else ""
    java = str(home / "bin" / ("java" + suffix)) if home else shutil.which("java")
    javac = str(home / "bin" / ("javac" + suffix)) if home else shutil.which("javac")
    if not java or not javac:
        parser.error("Java 21 JDK is required; set JAVA_HOME or --java-home")
    sources = sorted(str(f) for module in ("incidentlab-core", "incidentlab-cli")
                     for f in (root / module / "src/main/java").rglob("*.java"))
    try:
        with tempfile.TemporaryDirectory(prefix="incidentlab-lite-") as directory:
            subprocess.run([javac, "--release", "21", "-encoding", "UTF-8", "-d", directory] + sources,
                           cwd=root, check=True)
            command = [java, "-cp", directory, "engineering.incidentlab.cli.IncidentLabCli"]
            subprocess.run(command + ["doctor"], check=True)
            subprocess.run(command + ["list"], check=True)
            for scenario in ("SC-01", "SC-02", "SC-03", "SC-04"):
                for variant, expected in (("good", "PASS"), ("faulty", "FAIL")):
                    result = subprocess.run(command + ["verify-demo", scenario, variant],
                                            capture_output=True, text=True, check=True)
                    if "VERDICT=" + expected not in result.stdout:
                        raise ValueError("Unexpected local fixture verdict")
            subprocess.run([java, "-cp", directory, "engineering.incidentlab.core.SelfCheck"], check=True)
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        print("LOCAL_LITE_FAILED:", exc, file=sys.stderr)
        return 1
    print("LOCAL_LITE_PASS: 8 synthetic checker cases; FULL-E2E not executed")
    return 0

if __name__ == "__main__":
    sys.exit(main())
