#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
find incidentlab-core/src/main/java incidentlab-cli/src/main/java -name '*.java' -print0 | xargs -0 javac --release 21 -encoding UTF-8 -d "$out"
java -cp "$out" engineering.incidentlab.cli.IncidentLabCli doctor
java -cp "$out" engineering.incidentlab.cli.IncidentLabCli list
for s in SC-01 SC-02 SC-03 SC-04; do
  java -cp "$out" engineering.incidentlab.cli.IncidentLabCli verify-demo "$s" good | grep -q VERDICT=PASS
  java -cp "$out" engineering.incidentlab.cli.IncidentLabCli verify-demo "$s" faulty | grep -q VERDICT=FAIL
done
java -cp "$out" engineering.incidentlab.core.SelfCheck
