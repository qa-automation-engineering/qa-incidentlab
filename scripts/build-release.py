#!/usr/bin/env python3
"""Build distributions; final releases require exact-revision E2E, reproduction and security proof."""
import argparse
import collections
import datetime
import hashlib
import html
import json
from pathlib import Path
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]

def sha(data):
    return hashlib.sha256(data).hexdigest()

def jar(path, required):
    if not path.is_file():
        raise ValueError('Missing build artifact: ' + str(path))
    with zipfile.ZipFile(path) as archive:
        if archive.testzip() is not None or not set(required) <= set(archive.namelist()):
            raise ValueError('Incomplete JAR: ' + str(path))
    return path.read_bytes()

def archive(path, files):
    hashes = ''.join(sha(data) + '  ' + name + '\n' for name, data in sorted(files.items()))
    files = dict(files, SHA256SUMS=hashes.encode('utf-8'))
    with zipfile.ZipFile(path, 'w', compression=zipfile.ZIP_DEFLATED, compresslevel=9) as output:
        for name, data in sorted(files.items()):
            entry = zipfile.ZipInfo(name, date_time=(1980, 1, 1, 0, 0, 0))
            entry.compress_type = zipfile.ZIP_DEFLATED
            entry.external_attr = 0o100644 << 16
            output.writestr(entry, data)
    with zipfile.ZipFile(path) as result:
        if result.testzip() is not None:
            raise ValueError('Archive CRC failure')
        for line in result.read('SHA256SUMS').decode('utf-8').splitlines():
            digest, name = line.split('  ', 1)
            if sha(result.read(name)) != digest:
                raise ValueError('Archive SHA-256 failure')

def acceptance(args, revision):
    proof, records = {}, []
    for kind, directory, repeats in [('matrix', args.evidence_dir, 3), ('reproductions', args.reproductions_dir, 2)]:
        if directory is None:
            raise ValueError('Final releases require ' + kind + ' evidence')
        command = [sys.executable, str(ROOT / 'scripts/verify-suite.py'), str(directory), '--repeat', str(repeats), '--recursive']
        if kind == 'reproductions':
            command.append('--faults-only')
        subprocess.run(command, cwd=ROOT, check=True)
        for metadata_path in sorted(directory.rglob('metadata.json')):
            metadata = json.loads(metadata_path.read_text(encoding='utf-8'))
            if metadata['revision'] != revision:
                raise ValueError('Evidence belongs to a different source revision')
            verdict = json.loads((metadata_path.parent / 'verdict.json').read_text(encoding='utf-8'))
            records.append(dict(metadata, category=kind, verdict=verdict['status']))
            for path in metadata_path.parent.iterdir():
                if path.is_file():
                    proof['evidence/' + kind + '/' + metadata_path.parent.name + '/' + path.name] = path.read_bytes()
    if args.security_report is None:
        raise ValueError('Final releases require a dependency security report')
    if len(records) != 32 or len({record['runId'] for record in records}) != 32:
        raise ValueError('Matrix and reproductions must contain 32 independent runs')
    security = json.loads(args.security_report.read_text(encoding='utf-8'))
    if (security.get('status') != 'PASS' or security.get('findings') or security.get('packages', 0) < 30
            or security.get('revision') != revision):
        raise ValueError('Security acceptance has not passed for this revision')
    when = datetime.datetime.fromisoformat(security['timestamp'])
    age = datetime.datetime.now(datetime.timezone.utc) - when
    if age < -datetime.timedelta(minutes=5) or age > datetime.timedelta(days=1):
        raise ValueError('Security review must be current at release time')
    proof['report/security-audit.json'] = args.security_report.read_bytes()
    summary = {'revision': revision, 'matrixExperiments': 24, 'reproductions': 8,
               'dependencyPackages': security['packages'], 'knownVulnerabilityFindings': 0, 'runs': records}
    proof['report/acceptance.json'] = json.dumps(summary, indent=2).encode('utf-8')
    counts = collections.Counter((r['scenario'], r['variant'], r['verdict']) for r in records if r['category'] == 'matrix')
    rows = ''.join('<tr><td>' + html.escape(s) + '</td><td>' + html.escape(v) + '</td><td>'
                   + html.escape(outcome) + '</td><td>' + str(count) + '/3</td></tr>'
                   for (s, v, outcome), count in sorted(counts.items()))
    links = ''.join('<li>' + html.escape(r['category'] + ': ' + r['scenario'] + ' / ' + r['variant'])
                    + ' — ' + html.escape(r['runId']) + '</li>' for r in records)
    report = ('<!doctype html><meta charset="utf-8"><title>QA IncidentLab acceptance</title>'
        '<style>body{font:14px system-ui;background:#f7fbfa;color:#192f34;max-width:1080px;margin:32px auto;padding:24px}'
        'h1{font-size:26px}table{border-collapse:collapse;width:100%;background:white}th,td{text-align:left;padding:10px;border-bottom:1px solid #dce8e3}'
        'th{background:#dff4e9}code{background:#eee7fa;padding:3px}li{margin:7px 0}</style>'
        '<h1>QA IncidentLab 1.0 acceptance</h1><p>24 real matrix experiments and 8 explicit reproductions verified.</p>'
        '<p>Revision: <code>' + html.escape(revision) + '</code></p><p>OSV dependency inventory: '
        + str(security['packages']) + ' packages; 0 known findings at ' + html.escape(security['timestamp']) + '.</p>'
        '<table><tr><th>Scenario</th><th>Variant</th><th>Observed verdict</th><th>Matching trials</th></tr>' + rows + '</table>'
        '<p>FAIL is the required result for deliberately defective variants. All expected outcomes matched.</p>'
        '<p>Raw HTTP, database, Kafka, fault and invariant evidence is included under <code>evidence/</code>.'
        ' Each package has its own SHA256SUMS. Hashes establish integrity, not producer identity.</p>'
        '<h2>Run identifiers</h2><ul>' + links + '</ul>')
    proof['report/index.html'] = report.encode('utf-8')
    return proof, summary

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--evidence-dir', type=Path)
    parser.add_argument('--reproductions-dir', type=Path)
    parser.add_argument('--security-report', type=Path)
    args = parser.parse_args()
    namespace = {'m': 'http://maven.apache.org/POM/4.0.0'}
    version = ET.parse(ROOT / 'pom.xml').getroot().findtext('m:version', namespaces=namespace)
    if not version:
        raise ValueError('Missing release version')
    status = subprocess.check_output(['git', 'status', '--porcelain'], cwd=ROOT, text=True)
    if status.strip():
        raise ValueError('Commit reviewed source changes before packaging')
    revision = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
    tracked = subprocess.check_output(['git', 'ls-files', '-z'], cwd=ROOT).decode('utf-8').split('\0')
    sources = {name: (ROOT / name).read_bytes() for name in tracked if name}
    candidate = '-rc.' in version or 'SNAPSHOT' in version
    proof, summary = ({}, {}) if candidate else acceptance(args, revision)
    cli = jar(ROOT / 'incidentlab-cli/target' / ('incidentlab-cli-' + version + '-all.jar'),
              ['engineering/incidentlab/cli/IncidentLabCli.class', 'engineering/incidentlab/core/InvariantChecker.class'])
    runtime = {}
    for component in ('transfer', 'projection'):
        module = 'banking-' + component + '-service'
        runtime['bin/' + module + '.jar'] = jar(ROOT / module / 'target' / (module + '-' + version + '-exec.jar'),
            ['BOOT-INF/classes/engineering/incidentlab/' + component + '/' + component.title() + 'Application.class'])
    metadata = json.dumps({'version': version, 'revision': revision, 'prerelease': candidate,
        'acceptance': 'OPEN' if candidate else 'PASS', 'fullE2e': 'NOT_VERIFIED' if candidate else 'VERIFIED',
        'matrixExperiments': summary.get('matrixExperiments', 0), 'reproductions': summary.get('reproductions', 0)},
        indent=2).encode('utf-8')
    common = dict(proof, **{'RELEASE.json': metadata})
    sources.update(common)
    lite = dict(common, **{'incidentlab.jar': cli, 'LICENSE': (ROOT / 'LICENSE').read_bytes(),
        'verify-evidence.py': (ROOT / 'scripts/verify-evidence.py').read_bytes(),
        'verify-suite.py': (ROOT / 'scripts/verify-suite.py').read_bytes(),
        'README.md': ('# QA IncidentLab ' + version + ' LOCAL-LITE\n\n'
          'Requires Java 21. Offline verification requires Python 3. No Maven, Docker or internet is needed.\n\n'
          'java -jar incidentlab.jar doctor\njava -jar incidentlab.jar list\n'
          'java -jar incidentlab.jar verify-demo SC-01 good\n\n'
          'Open report/index.html for the real acceptance report, when included.\n'
          'python verify-suite.py evidence/matrix --repeat 3\n'
          'python verify-suite.py evidence/reproductions --repeat 2 --faults-only\n\n'
          'CLI demo fixtures are synthetic and are separate from the collected real evidence.\n').encode('utf-8')})
    output = ROOT / 'target/release'
    output.mkdir(parents=True, exist_ok=True)
    variants = {'source': sources, 'local-lite': lite,
                'full': dict(sources, **runtime, **{'bin/incidentlab.jar': cli})}
    if proof:
        variants['evidence'] = dict(common, **{k: lite[k] for k in ('verify-evidence.py', 'verify-suite.py', 'LICENSE')})
    results = []
    for kind, files in variants.items():
        path = output / ('qa-incidentlab-' + version + '-' + kind + '.zip')
        archive(path, files)
        results.append({'name': path.name, 'bytes': path.stat().st_size, 'sha256': sha(path.read_bytes())})
    (output / 'release-manifest.json').write_text(json.dumps(results, indent=2), encoding='utf-8')
    (output / 'SHA256SUMS').write_text(''.join(r['sha256'] + '  ' + r['name'] + '\n' for r in results), encoding='utf-8')
    print(json.dumps(results, indent=2))

if __name__ == '__main__':
    main()
