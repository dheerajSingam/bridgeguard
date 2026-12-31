#!/usr/bin/env python3
"""Compare the generated frameworks with a particular BridgeGuard CLI build."""
import argparse
from concurrent.futures import ThreadPoolExecutor, as_completed
import json
from pathlib import Path
import shutil
import subprocess

from run import command


def comparison(row, matrix, output, cli):
    name = row['id']
    folder = output / name
    folder.mkdir()
    # Each Swift pattern was built alone in the compiler experiment. Use one actual
    # measured pattern for the normal CLI contract, preferring a reproduced failure.
    patterns = [f for f in row['fixtures'] if f['baseline']['exitCode'] == 0 and f.get('candidate', {}).get('exitCode') in (0, 1)]
    if not patterns:
        return {'id': name, 'status': 'INCONCLUSIVE', 'reason': 'No validated baseline/candidate Swift pattern'}
    pattern = next((f for f in patterns if f['candidate']['exitCode'] == 1), patterns[0])
    fixtures = folder / 'fixtures'
    fixtures.mkdir()
    filename = pattern['name'] + '.swift'
    shutil.copyfile(matrix / name / 'fixtures' / filename, fixtures / filename)
    report_path = folder / 'bridgeguard.json'
    result = command(folder, 'bridgeguard', [cli, 'check', '--old', matrix / 'baseline/Shared.framework',
        '--new', matrix / name / 'Shared.framework', '--fixtures', fixtures, '--format', 'json', '--report', report_path], timeout=420)
    record = {'id': name, 'compilerStatus': row['status'], 'selectedPattern': pattern['name'], 'command': result}
    if report_path.is_file():
        report = json.loads(report_path.read_text())
        record.update({'structuralStatus': report.get('structuralStatus'),
                       'contractStatus': (report.get('contracts') or {}).get('status'),
                       'extractionError': report.get('extractionError'),
                       'rules': [{'id': f['ruleId'], 'severity': f['severity'], 'message': f.get('message')} for f in report.get('findings', [])]})
    expected_contract = 'CONFIRMED_INCOMPATIBILITY' if pattern['candidate']['exitCode'] == 1 else 'PASSED'
    record['matchesCompiler'] = record.get('contractStatus') == expected_contract and not record.get('extractionError')
    if expected_contract == 'CONFIRMED_INCOMPATIBILITY':
        record['matchesCompiler'] = record['matchesCompiler'] and result['exitCode'] == 1
    print(f'{name}: structural {record.get("structuralStatus")}, contract {record.get("contractStatus")}, exit {result["exitCode"]}', flush=True)
    return record


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--matrix', required=True, type=Path)
    parser.add_argument('--cli', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--jobs', type=int, default=2)
    parser.add_argument('--case', action='append')
    args = parser.parse_args()
    if args.jobs < 1:
        parser.error('--jobs must be positive')
    matrix, cli, output = args.matrix.resolve(), args.cli.resolve(), args.output.resolve()
    cases = json.loads((matrix / 'results.json').read_text())['scenarios']
    if args.case:
        if not set(args.case).issubset({item['id'] for item in cases}):
            parser.error('Unknown case')
        cases = [item for item in cases if item['id'] in args.case]
    if not cases:
        parser.error('No completed scenarios to compare')
    output.mkdir(parents=True)
    evidence = {'schemaVersion': 1, 'scope': 'Normal live BridgeGuard check; one previously measured Swift usage pattern per real framework case',
                'bridgeguard': subprocess.check_output([cli, '--version'], text=True).strip(), 'scenarios': []}
    with ThreadPoolExecutor(max_workers=args.jobs) as pool:
        pending = [pool.submit(comparison, row, matrix, output, cli) for row in cases]
        try:
            for future in as_completed(pending):
                evidence['scenarios'].append(future.result())
                evidence['scenarios'].sort(key=lambda row: row['id'])
                (output / 'results.json').write_text(json.dumps(evidence, indent=2) + '\n')
        except KeyboardInterrupt:
            pool.shutdown(wait=False, cancel_futures=True)
            raise
    return 0 if all(row.get('matchesCompiler') for row in evidence['scenarios']) else 1


if __name__ == '__main__':
    raise SystemExit(main())
