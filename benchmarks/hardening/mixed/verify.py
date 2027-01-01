#!/usr/bin/env python3
"""Audit mixed native framework changes with independent Swift evidence and both CLI policies."""
import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor, as_completed
import json
from pathlib import Path
import subprocess
import sys
from threading import Event

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from run import command

HERE = Path(__file__).resolve().parent


def snapshot(folder, cli, label, framework, extra_args=()):
    result = command(folder, label, [cli, 'snapshot', '--framework', framework,
                                     '--output', folder / (label + '.json'), *extra_args])
    return result


def compare(folder, cli, label, baseline, candidate, coverage, contract=None):
    report = folder / (label + '.json')
    arguments = [cli, 'compare', '--baseline', baseline, '--candidate', candidate,
                 '--coverage', coverage, '--format', 'json', '--report', report]
    if contract is not None:
        fixtures, old, new = contract
        arguments += ['--fixtures', fixtures, '--old', old, '--new', new]
    result = command(folder, label, arguments, timeout=420)
    if report.is_file():
        data = json.loads(report.read_text())
        result.update({
            'structuralStatus': data.get('structuralStatus'),
            'overallStatus': data.get('overallStatus'),
            'policyVerdict': data.get('policyVerdict'),
            'coverageOnly': data.get('coverageOnly'),
            'coverageWarnings': data.get('coverageWarnings'),
            'contracts': (data.get('contracts') or {}).get('status'),
            'findings': [{key: f.get(key) for key in ('ruleId', 'severity', 'identity', 'message')}
                         for f in data.get('findings', [])],
        })
        if data.get('contracts'):
            result['compilerDiagnostics'] = (data['contracts'].get('candidateCompile') or {}).get('stderr')
    return result


def audit_case(row, matrix, output, cli, baseline, unrelated, policy_expectations, cancelled):
    name = row['id']
    folder = output / name
    folder.mkdir()
    old = matrix / 'baseline/Shared.framework'
    new = matrix / name / 'Shared.framework'
    evidence = {'id': name, 'compilerStatus': row['status'], 'hypothesisMatched': row['hypothesisMatched'],
                'swift': row['fixtures'], 'digesterDiagnostics': row.get('digesterDiagnostics', []),
                'checks': {}, 'violations': []}
    if cancelled.is_set():
        evidence['violations'].append('Audit cancelled before extraction')
        return evidence
    for label in ('klib', 'klibAbi', 'framework', 'import', 'digester', 'symbolgraph'):
        if row['build'].get(label, {}).get('exitCode') != 0:
            evidence['violations'].append(f'Independent {label} failed')
    if row.get('digesterCompare', {}).get('exitCode') != 0:
        evidence['violations'].append('Independent digester comparison failed')
    if not row['hypothesisMatched']:
        evidence['violations'].append('Independent Swift result differs from predeclared expectation')
    if row['status'] == 'INCONCLUSIVE':
        evidence['violations'].append('Native fixture workload inconclusive')
        return evidence
    evidence['snapshot'] = snapshot(folder, cli, 'candidate', new)
    if evidence['snapshot']['exitCode'] != 0:
        evidence['violations'].append('Candidate snapshot failed')
        return evidence
    candidate = folder / 'candidate.json'
    # Compile every independently validated old usage together, including alternative passing usages.
    # Each source uses the function name "usage"; rename functions to avoid collisions.
    fixtures = folder / 'fixtures'
    fixtures.mkdir()
    for index, probe in enumerate(row['fixtures']):
        if probe['baseline']['exitCode'] == 0:
            source = matrix / name / 'fixtures' / (probe['name'] + '.swift')
            (fixtures / source.name).write_text(source.read_text().replace('func usage(', f'func usage{index}('))
    for policy in ('observed', 'strict'):
        for label, contract in (
            ('structural', None),
            ('unrelated', (unrelated, old, new)),
            ('contract', (fixtures, old, new)),
        ):
            if cancelled.is_set():
                evidence['violations'].append('Audit cancelled before remaining policy comparisons')
                return evidence
            key = f'{policy}-{label}'
            measurement = compare(folder, cli, key, baseline, candidate, policy, contract)
            evidence['checks'][key] = measurement
            code = measurement['exitCode']
            if code not in (0, 1, 3):
                evidence['violations'].append(f'{key}: unexpected exit {code}')
            verdict = measurement.get('policyVerdict')
            expected_verdict = {0: 'PASS', 1: 'FAIL', 3: 'REVIEW'}.get(code)
            # v0.2.0 has no policyVerdict; retain its actual exits for before/after evidence.
            if verdict is not None and verdict != expected_verdict:
                evidence['violations'].append(f'{key}: policy verdict {verdict} disagrees with exit {code}')
            if label == 'unrelated' and measurement.get('contracts') != 'PASSED':
                evidence['violations'].append(f'{key}: stable unrelated fixture did not pass')
            if row['status'] == 'BREAKING_USAGE':
                if code == 0:
                    evidence['violations'].append(f'{key}: breaking Swift change silently passed')
                if label == 'contract' and (code != 1 or measurement.get('contracts') != 'CONFIRMED_INCOMPATIBILITY'):
                    evidence['violations'].append(f'{key}: failed to propagate independently established Swift regression')
            if (policy == 'observed' and policy_expectations.get(name) == 'OBSERVED_PASS' and
                    code != 0):
                evidence['violations'].append(f'{key}: compatible control requires review or failed')
    print(f'{name}: {row["status"]}; observed structural exit {evidence["checks"]["observed-structural"]["exitCode"]}; '
          f'{len(evidence["violations"])} violations', flush=True)
    return evidence


def controlled_policy_checks(output, cli, baseline, matrix, unrelated):
    folder = output / 'controlled'
    folder.mkdir()
    checks = []
    baseline_data = json.loads(baseline.read_text())
    candidate_file = output / 'method-removed/candidate.json'
    removed = json.loads(candidate_file.read_text()) if candidate_file.is_file() else None
    for name, data, old, new, expect_review in (
        ('incomplete-removal', removed, 'baseline', 'method-removed', True),
        ('provenance-removal', removed, 'baseline', 'method-removed', True),
        ('provenance-unchanged', baseline_data, 'baseline', 'baseline', False),
    ):
        # Metadata changes are deliberate controlled tests, not actual extraction with another compiler.
        if data is None:
            continue
        candidate = json.loads(json.dumps(data))
        if name == 'incomplete-removal':
            candidate['extraction']['completeKinds'] = []
            candidate['extraction']['completeScopes'] = []
        else:
            candidate['extraction']['toolchain']['kotlinCompilerVersion'] = 'controlled-different-version'
        dest = folder / f'{name}-snapshot.json'
        dest.write_text(json.dumps(candidate))
        for coverage in ('observed', 'strict'):
            result = compare(folder, cli, f'{name}-{coverage}', baseline, dest, coverage,
                             (unrelated, matrix / old / 'Shared.framework', matrix / new / 'Shared.framework'))
            result.update({'id': name, 'coverage': coverage, 'controlledMetadata': True,
                           'violations': []})
            if result.get('contracts') != 'PASSED' or result['exitCode'] not in (0, 1, 3):
                result['violations'].append('Expected a normal comparison with unrelated passing Swift fixture')
            if expect_review and result['exitCode'] == 0:
                result['violations'].append('Unresolved removal silently accepted')
            if name == 'provenance-unchanged' and result['exitCode'] == 1:
                result['violations'].append('Identical observations reported as confirmed break')
            checks.append(result)
    if (output / 'underscore-removed/candidate.json').is_file():
        # The supplied Clang argument intentionally disables matching live digester
        # evidence. An omitted underscore export makes graph observations identical.
        options = ('--compiler-arg', '-Xcc', '--compiler-arg', '-DBRIDGEGUARD_TEST=1')
        old = matrix / 'baseline/Shared.framework'
        new = matrix / 'underscore-removed/Shared.framework'
        old_result = snapshot(folder, cli, 'graph-only-baseline', old, options)
        new_result = snapshot(folder, cli, 'graph-only-candidate', new, options)
        for coverage in ('observed', 'strict'):
            label = f'graph-only-underscore-removal-{coverage}'
            violations = []
            if old_result['exitCode'] != 0 or new_result['exitCode'] != 0:
                result = {'exitCode': None}
                violations.append('Graph-only actual framework snapshot failed')
            else:
                result = compare(folder, cli, label, folder / 'graph-only-baseline.json',
                                 folder / 'graph-only-candidate.json', coverage, (unrelated, old, new))
                if result['exitCode'] != 3 or result.get('contracts') != 'PASSED':
                    violations.append('Unknown live coverage should require review despite unrelated passing Swift fixture')
            result.update({'id': 'graph-only-underscore-removal', 'coverage': coverage,
                           'controlledMetadata': False, 'violations': violations,
                           'baselineSnapshot': old_result, 'candidateSnapshot': new_result})
            checks.append(result)
    return checks


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--matrix', required=True, type=Path)
    parser.add_argument('--cli', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--jobs', type=int, default=3)
    parser.add_argument('--case', action='append')
    parser.add_argument('--cases', type=Path, default=HERE / 'cases.json', help='Scenario definitions used to build the native matrix')
    args = parser.parse_args()
    matrix, cli, output = args.matrix.resolve(), args.cli.resolve(), args.output.resolve()
    output.mkdir(parents=True)
    data = json.loads((matrix / 'results.json').read_text())
    unrelated = output / 'unrelated'
    unrelated.mkdir()
    (unrelated / 'Stable.swift').write_text('import Shared\nfunc keep(_ service: Service) { _ = service.label }\n')
    evidence = {'schemaVersion': 1, 'scope': 'Mixed authored Kotlin/Native framework with independent Swift checks',
                'bridgeguard': subprocess.check_output([cli, '--version'], text=True).strip(),
                'baseline': snapshot(output, cli, 'baseline', matrix / 'baseline/Shared.framework'),
                'cases': [], 'controlled': []}
    output_file = output / 'results.json'

    def save():
        output_file.write_text(json.dumps(evidence, indent=2) + '\n')

    save()
    if evidence['baseline']['exitCode'] != 0:
        return 2
    baseline = output / 'baseline.json'
    expectations = {c['id']: c.get('structuralPolicyExpectation')
                    for c in json.loads(args.cases.read_text())}
    rows = [r for r in data['scenarios'] if not args.case or r['id'] in args.case]
    expected = set(args.case or expectations.keys())
    if not rows or {r['id'] for r in rows} != expected or len(rows) != len(expected):
        parser.error('Matrix does not contain exactly the requested cases')
    if any(data['baseline'].get(label, {}).get('exitCode') != 0 for label in
           ('klib', 'klibAbi', 'framework', 'import', 'digester', 'symbolgraph')):
        parser.error('Baseline native compilation or extraction evidence is incomplete')
    cancelled = Event()
    with ThreadPoolExecutor(max_workers=args.jobs) as pool:
        jobs = [pool.submit(audit_case, row, matrix, output, cli, baseline, unrelated, expectations, cancelled) for row in rows]
        try:
            for future in as_completed(jobs):
                evidence['cases'].append(future.result())
                evidence['cases'].sort(key=lambda c: c['id'])
                save()
        except KeyboardInterrupt:
            cancelled.set()
            pool.shutdown(wait=False, cancel_futures=True)
            raise
    evidence['controlled'] = controlled_policy_checks(output, cli, baseline, matrix, unrelated)
    counts = Counter(c['checks'].get('observed-structural', {}).get('structuralStatus', 'UNOBSERVED')
                     for c in evidence['cases'])
    violations = sum(len(c['violations']) for c in evidence['cases'] + evidence['controlled'])
    evidence['summary'] = {'structuralCounts': dict(counts), 'caseCount': len(rows), 'violations': violations}
    save()
    return 1 if violations else 0


if __name__ == '__main__':
    raise SystemExit(main())
