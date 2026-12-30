#!/usr/bin/env python3
"""Build actual Kotlin/Native frameworks and compare unchanged Swift usage patterns."""
import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
from hashlib import sha256
import json
from pathlib import Path
import subprocess
import time

HERE = Path(__file__).resolve().parent
TARGET = 'arm64-apple-ios15.0-simulator'


def command(folder, label, argv, timeout=300):
    args = [str(arg) for arg in argv]
    start = time.monotonic()
    try:
        process = subprocess.run(args, capture_output=True, text=True, timeout=timeout)
        code, stdout, stderr = process.returncode, process.stdout, process.stderr
    except subprocess.TimeoutExpired as exc:
        code = None
        stdout = (exc.stdout or b'').decode(errors='replace')
        stderr = 'Command timed out'
    (folder / (label + '.stdout')).write_text(stdout)
    (folder / (label + '.stderr')).write_text(stderr)
    return {'command': args, 'exitCode': code, 'elapsedSeconds': round(time.monotonic() - start, 3)}


def build(folder, source, compiler, sdk):
    folder.mkdir()
    kotlin = folder / 'Api.kt'
    kotlin.write_text(source)
    library = folder / 'SharedKlib'
    record = {'klib': command(folder, 'klib', [compiler, '-p', 'library', '-target', 'ios_simulator_arm64',
        '-Xmulti-platform', f'-Xcommon-sources={kotlin}', '-module-name', 'Shared', '-o', library, kotlin])}
    if record['klib']['exitCode'] != 0:
        return record
    record['klibAbi'] = command(folder, 'klib-abi', [compiler.with_name('klib'), 'dump-abi', f'{library}.klib'])
    record['framework'] = command(folder, 'framework', [compiler, '-p', 'framework', '-target', 'ios_simulator_arm64',
        '-Xstatic-framework', '-opt', f'-Xinclude={library}.klib', '-o', folder / 'Shared'])
    if record['framework']['exitCode'] != 0:
        return record
    header = folder / 'Shared.framework/Headers/Shared.h'
    record['headerSha256'] = sha256(header.read_bytes()).hexdigest()
    probe = folder / 'Import.swift'
    probe.write_text('import Shared\n')
    record['import'] = swift(folder, 'import', probe, sdk)
    if record['import']['exitCode'] != 0:
        return record
    record['digester'] = command(folder, 'digester', ['xcrun', 'swift-api-digester', '-dump-sdk', '-module', 'Shared',
        '-target', TARGET, '-sdk', sdk, '-F', folder, '-module-cache-path', folder / 'cache', '-o', folder / 'digest.json'])
    graphs = folder / 'graphs'
    graphs.mkdir()
    record['symbolgraph'] = command(folder, 'symbolgraph', ['xcrun', 'swift-symbolgraph-extract', '-module-name', 'Shared',
        '-target', TARGET, '-sdk', sdk, '-F', folder, '-module-cache-path', folder / 'cache',
        '-minimum-access-level', 'public', '-output-dir', graphs])
    return record


def swift(folder, name, source, sdk):
    result = command(folder, name, ['xcrun', 'swiftc', '-typecheck', '-target', TARGET, '-sdk', sdk,
        '-F', folder, '-module-cache-path', folder / 'cache', source])
    result['diagnostics'] = (folder / (name + '.stderr')).read_text().splitlines()
    return result


def scenario(item, baseline, source, output, compiler, sdk):
    name = item['id']
    folder = output / name
    replacement = item['replacement']
    if source.count(replacement['old']) != 1:
        raise ValueError(f'{name}: expected exactly one baseline replacement')
    record = {'id': name, 'build': build(folder, source.replace(replacement['old'], replacement['new']), compiler, sdk),
              'fixtures': [], 'status': 'INCONCLUSIVE'}
    if record['build'].get('klibAbi', {}).get('exitCode') == 0 and (baseline / 'klib-abi.stdout').is_file():
        record['klibAbiChanged'] = (baseline / 'klib-abi.stdout').read_bytes() != (folder / 'klib-abi.stdout').read_bytes()
    fixtures = folder / 'fixtures'
    fixtures.mkdir()
    for item_fixture in item['fixtures']:
        filename = item_fixture['name'] + '.swift'
        fixture = fixtures / filename
        fixture.write_text('import Foundation\nimport Shared\n\n' + item_fixture['source'] + '\n')
        measurement = {'name': item_fixture['name'], 'expectedCandidateExit': item_fixture['expectedCandidateExit']}
        # Unique names in the common baseline directory avoid collisions between workers.
        measurement['baseline'] = swift(baseline, f'{name}-{item_fixture["name"]}', fixture, sdk)
        if record['build'].get('import', {}).get('exitCode') == 0:
            measurement['candidate'] = swift(folder, item_fixture['name'], fixture, sdk)
        record['fixtures'].append(measurement)
    if record['build'].get('digester', {}).get('exitCode') == 0:
        diagnostics = folder / 'digest-diagnostics.txt'
        record['digesterCompare'] = command(folder, 'digester-compare', ['xcrun', 'swift-api-digester', '-diagnose-sdk',
            '-input-paths', baseline / 'digest.json', '-input-paths', folder / 'digest.json', '-o', diagnostics])
        if diagnostics.is_file():
            record['digesterDiagnostics'] = [line for line in diagnostics.read_text().splitlines()
                                            if line.strip() and not line.startswith('/*')]
    if record['fixtures'] and all(f['baseline']['exitCode'] == 0 and f.get('candidate', {}).get('exitCode') in (0, 1) for f in record['fixtures']):
        record['status'] = 'BREAKING_USAGE' if any(f['candidate']['exitCode'] == 1 for f in record['fixtures']) else 'PASSING_USAGE'
    record['hypothesisMatched'] = record['status'] != 'INCONCLUSIVE' and all(
        f['candidate']['exitCode'] == f['expectedCandidateExit'] for f in record['fixtures'])
    print(f'{name}: {record["status"]}, hypothesis matched = {record["hypothesisMatched"]}', flush=True)
    return record


def compact(results, output):
    """Retain actual measured outcomes and diagnostics in a portable evidence file."""
    def measure(command_record):
        return {key: command_record[key] for key in ('exitCode', 'elapsedSeconds')}

    def builds(record):
        return {key: measure(value) if isinstance(value, dict) else value for key, value in record.items()}

    def fixture_result(fixture):
        row = {key: fixture[key] for key in ('name', 'expectedCandidateExit')}
        for side in ('baseline', 'candidate'):
            if side in fixture:
                row[side] = measure(fixture[side])
                row[side]['diagnostics'] = [line.replace(str(output), '<MATRIX>') for line in fixture[side]['diagnostics']]
        return row

    evidence = {key: value for key, value in results.items() if key not in ('baseline', 'scenarios')}
    evidence['baseline'] = builds(results['baseline'])
    evidence['scenarios'] = []
    for row in results['scenarios']:
        observation = {key: row[key] for key in ('id', 'status', 'hypothesisMatched')}
        observation['build'] = builds(row['build'])
        if 'klibAbiChanged' in row:
            observation['klibAbiChanged'] = row['klibAbiChanged']
        observation['fixtures'] = [fixture_result(fixture) for fixture in row['fixtures']]
        if 'digesterCompare' in row:
            observation['digesterCompare'] = measure(row['digesterCompare'])
            observation['digesterDiagnostics'] = row.get('digesterDiagnostics', [])
        evidence['scenarios'].append(observation)
    return evidence


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--konanc', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--jobs', type=int, default=2)
    parser.add_argument('--case', action='append')
    parser.add_argument('--baseline-source', type=Path, default=HERE / 'Baseline.kt')
    parser.add_argument('--cases', type=Path, default=HERE / 'cases.json')
    args = parser.parse_args()
    if args.jobs < 1:
        parser.error('--jobs must be positive')
    compiler = args.konanc.resolve()
    output = args.output.resolve()
    cases = json.loads(args.cases.read_text())
    if args.case:
        if not set(args.case).issubset({item['id'] for item in cases}):
            parser.error('Unknown case')
        cases = [item for item in cases if item['id'] in args.case]
    output.mkdir(parents=True, exist_ok=False)
    sdk = subprocess.check_output(['xcrun', '--sdk', 'iphonesimulator', '--show-sdk-path'], text=True).strip()
    version = subprocess.run([compiler, '-version'], text=True, capture_output=True, check=True)
    results = {'schemaVersion': 1, 'scope': 'Authored Kotlin/Native framework experiment using unchanged Swift consumer source',
               'target': TARGET, 'kotlinNative': (version.stdout + version.stderr).strip(),
               'xcode': subprocess.check_output(['xcodebuild', '-version'], text=True).strip(),
               'swift': subprocess.check_output(['xcrun', 'swiftc', '--version'], text=True).strip(),
               'sdk': subprocess.check_output(['xcrun', '--sdk', 'iphonesimulator', '--show-sdk-version'], text=True).strip(),
               'scenarios': []}
    source = args.baseline_source.read_text()
    baseline = output / 'baseline'
    results['baseline'] = build(baseline, source, compiler, sdk)
    def save():
        (output / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
        (output / 'observations.json').write_text(json.dumps(compact(results, output), indent=2) + '\n')
    save()
    if results['baseline'].get('import', {}).get('exitCode') != 0:
        print('Baseline build or Swift import failed; see logs', flush=True)
        return 2
    with ThreadPoolExecutor(max_workers=args.jobs) as pool:
        futures = [pool.submit(scenario, item, baseline, source, output, compiler, sdk) for item in cases]
        for future in as_completed(futures):
            results['scenarios'].append(future.result())
            results['scenarios'].sort(key=lambda item: item['id'])
            save()
    if any(row['status'] == 'INCONCLUSIVE' for row in results['scenarios']):
        return 2
    return 0 if all(row['hypothesisMatched'] for row in results['scenarios']) else 1


if __name__ == '__main__':
    raise SystemExit(main())
