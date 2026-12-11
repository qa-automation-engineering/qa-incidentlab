#!/usr/bin/env python3
"""Package the verified RC build. Never promotes unexecuted E2E checks to final acceptance."""
import hashlib
import json
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
def sha(data):
    return hashlib.sha256(data).hexdigest()
def jar(path, required):
    if not path.is_file():
        raise ValueError("Missing build artifact: " + str(path))
    with zipfile.ZipFile(path) as archive:
        if archive.testzip() is not None or not set(required) <= set(archive.namelist()):
            raise ValueError("Incomplete JAR: " + str(path))
    return path.read_bytes()
def archive(path, files):
    hashes = "".join(sha(data) + "  " + name + "\n" for name, data in sorted(files.items()))
    files = dict(files, SHA256SUMS=hashes.encode("utf-8"))
    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as output:
        for name, data in sorted(files.items()):
            entry = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            entry.compress_type = zipfile.ZIP_DEFLATED
            entry.external_attr = 0o100644 << 16
            output.writestr(entry, data)
    with zipfile.ZipFile(path) as result:
        if result.testzip() is not None:
            raise ValueError("Archive CRC failure")
        for line in result.read("SHA256SUMS").decode("utf-8").splitlines():
            digest, name = line.split("  ", 1)
            if sha(result.read(name)) != digest:
                raise ValueError("Archive SHA-256 failure")
def main():
    namespace = {"m": "http://maven.apache.org/POM/4.0.0"}
    version = ET.parse(ROOT / "pom.xml").getroot().findtext("m:version", namespaces=namespace)
    if not version or "-rc." not in version:
        raise ValueError("This packager produces release candidates only")
    status = subprocess.check_output(["git", "status", "--porcelain"], cwd=ROOT, text=True)
    if status.strip():
        raise ValueError("Commit reviewed source changes before packaging")
    revision = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    tracked = subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT).decode("utf-8").split("\0")
    sources = {name: (ROOT / name).read_bytes() for name in tracked if name}
    cli = jar(ROOT / "incidentlab-cli/target" / ("incidentlab-cli-" + version + "-all.jar"),
              ["engineering/incidentlab/cli/IncidentLabCli.class",
               "engineering/incidentlab/core/InvariantChecker.class", "META-INF/MANIFEST.MF"])
    runtime = {}
    for component in ("transfer", "projection"):
        module = "banking-" + component + "-service"
        runtime["bin/" + module + ".jar"] = jar(ROOT / module / "target" / (module + "-" + version + "-exec.jar"),
            ["BOOT-INF/classes/engineering/incidentlab/" + component + "/" + component.title() + "Application.class"])
    metadata = json.dumps({"version": version, "revision": revision, "prerelease": True,
        "acceptance": "OPEN", "fullE2e": "NOT_VERIFIED",
        "note": "Compilation and component tests do not establish distributed fault reproduction."},
        indent=2).encode("utf-8")
    sources["RELEASE.json"] = metadata
    lite = {"incidentlab.jar": cli, "LICENSE": (ROOT / "LICENSE").read_bytes(),
        "RELEASE.json": metadata,
        "verify-evidence.py": (ROOT / "scripts/verify-evidence.py").read_bytes(),
        "verify-suite.py": (ROOT / "scripts/verify-suite.py").read_bytes(),
        "README.md": ("# QA IncidentLab " + version + " LOCAL-LITE\n\n"
          "Java 21 is required. No Maven, Docker or network access is needed.\n\n"
          "Run: java -jar incidentlab.jar doctor\n"
          "List: java -jar incidentlab.jar list\n"
          "Check a synthetic example: java -jar incidentlab.jar verify-demo SC-01 good\n"
          "Verify a previously collected package: python verify-evidence.py PATH\n\n"
          "Synthetic examples do not establish FULL-E2E correctness. Version 1.0 acceptance is open.\n").encode("utf-8")}
    output = ROOT / "target/release"
    output.mkdir(parents=True, exist_ok=True)
    variants = {"source": sources, "local-lite": lite,
                "full": dict(sources, **runtime, **{"bin/incidentlab.jar": cli})}
    results = []
    for kind, files in variants.items():
        path = output / ("qa-incidentlab-" + version + "-" + kind + ".zip")
        archive(path, files)
        results.append({"name": path.name, "path": str(path), "bytes": path.stat().st_size,
                        "sha256": sha(path.read_bytes())})
    print(json.dumps(results, indent=2))
    (output / "release-manifest.json").write_text(json.dumps(results, indent=2), encoding="utf-8")

if __name__ == "__main__":
    main()
