#!/usr/bin/env python3
"""Verify incomplete graph evidence and extraction provenance with captured native artifacts."""
import argparse
import json
from pathlib import Path
import shutil
import subprocess

from run import TARGET, command


def snapshot(cli, output, name, options):
    path = output / f'{name}.json'
    result = command(output, name, [cli, 'snapshot', *options, '--output', path])
    if result['exitCode'] != 0:
        raise RuntimeError(f'{name} failed; inspect {name}.stderr')
    return path


def compare(cli, output, name, baseline, candidate):
    report = output / f'{name}.json'
    result = command(output, name, [cli, 'compare', '--baseline', baseline, '--candidate', candidate,
                                     '--format', 'json', '--report', report])
    if report.is_file():
        data = json.loads(report.read_text())
        result.update({'structuralStatus': data['structuralStatus'], 'coverageWarnings': data['coverageWarnings'],
                       'acceptedUnchangedObservations': data['acceptedUnchangedObservations'],
                       'findings': [{'ruleId': f['ruleId'], 'severity': f['severity'], 'message': f['message']}
                                    for f in data['findings']]})
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--matrix', required=True, type=Path)
    parser.add_argument('--cli', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--legacy-swift', type=Path, help='Optional older swift-symbolgraph-extract executable')
    args = parser.parse_args()
    matrix, cli, output = args.matrix.resolve(), args.cli.resolve(), args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    evidence = {'schemaVersion': 1, 'bridgeguard': subprocess.check_output([cli, '--version'], text=True).strip(),
                'scope': 'Actual compiler-derived KMP graphs; explicit incomplete-coverage and provenance comparison experiments'}
    def save():
        (output / 'results.json').write_text(json.dumps(evidence, indent=2) + '\n')

    baseline_graphs = matrix / 'baseline/graphs'
    baseline = snapshot(cli, output, 'graph-baseline', ['--graphs', baseline_graphs, '--module', 'Shared'])
    removed = snapshot(cli, output, 'graph-removed', ['--graphs', matrix / 'method-removed/graphs', '--module', 'Shared'])
    evidence['incompleteRemoval'] = compare(cli, output, 'incomplete-removal', baseline, removed)
    save()

    # A capture can lose declarations; deliberately omit only the method from a copy
    # of genuine graphs of the unchanged framework, preserving all other observations.
    partial = output / 'partial-graphs'
    shutil.copytree(baseline_graphs, partial)
    primary_graph = partial / 'Shared.symbols.json'
    graph = json.loads(primary_graph.read_text())
    identities = {item['identifier']['precise'] for item in graph['symbols']
                  if item['names']['title'] == 'removeMe()'}
    if len(identities) != 1:
        raise RuntimeError('Expected one removeMe() symbol in genuine baseline graph')
    graph['symbols'] = [item for item in graph['symbols'] if item['identifier']['precise'] not in identities]
    graph['relationships'] = [relation for relation in graph['relationships']
                              if relation['source'] not in identities and relation['target'] not in identities]
    primary_graph.write_text(json.dumps(graph) + '\n')
    partial_snapshot = snapshot(cli, output, 'graph-partial', ['--graphs', partial, '--module', 'Shared'])
    evidence['controlledGraphOmission'] = compare(cli, output, 'controlled-graph-omission', baseline, partial_snapshot)
    save()

    framework = matrix / 'baseline/Shared.framework'
    target15 = snapshot(cli, output, 'deployment15', ['--framework', framework, '--deployment-target', '15.0'])
    target16 = snapshot(cli, output, 'deployment16', ['--framework', framework, '--deployment-target', '16.0'])
    evidence['actualDeploymentMismatch'] = compare(cli, output, 'deployment-mismatch', target15, target16)
    save()

    if args.legacy_swift:
        legacy = args.legacy_swift.absolute()
        legacy_version = subprocess.run([legacy.with_name('swiftc'), '--version'], capture_output=True, text=True, check=True)
        sdk = subprocess.check_output(['xcrun', '--sdk', 'iphonesimulator', '--show-sdk-path'], text=True).strip()
        old_graphs = output / 'old-toolchain-graphs'
        old_graphs.mkdir()
        probe = command(output, 'legacy-graph', [legacy, '-module-name', 'Shared', '-target', TARGET,
            '-sdk', sdk, '-F', framework.parent, '-module-cache-path', output / 'legacy-cache',
            '-minimum-access-level', 'public', '-output-dir', old_graphs])
        probe['version'] = (legacy_version.stdout + legacy_version.stderr).strip()
        diagnostic_lines = (output / 'legacy-graph.stderr').read_text().splitlines()
        probe['diagnostics'] = diagnostic_lines[:15] + [line for line in diagnostic_lines if 'error:' in line][:15]
        evidence['legacyToolchainExtraction'] = probe
        if probe['exitCode'] == 0 and list(old_graphs.glob('*.symbols.json')):
            legacy_snapshot = snapshot(cli, output, 'legacy-snapshot', ['--graphs', old_graphs, '--module', 'Shared'])
            evidence['actualSwiftVersionMismatch'] = compare(cli, output, 'legacy-version-mismatch', legacy_snapshot, baseline)
        else:
            # The old compiler cannot make a same-target snapshot on this SDK. Verify
            # the policy explicitly with actual current declarations and controlled
            # metadata copied from the observed older compiler version.
            model = json.loads(baseline.read_text())
            legacy_swift_version = next(line for line in probe['version'].splitlines() if 'Apple Swift version' in line)
            model['extraction']['toolchain']['swift'] = legacy_swift_version[legacy_swift_version.index('Apple Swift version'):]
            simulated = output / 'controlled-legacy-metadata.json'
            simulated.write_text(json.dumps(model, indent=2) + '\n')
            evidence['controlledSwiftVersionMismatch'] = compare(cli, output, 'controlled-version-mismatch', simulated, baseline)
        save()

    comparisons = [result for key, result in evidence.items() if isinstance(result, dict) and key != 'legacyToolchainExtraction']
    valid = all(result.get('exitCode') == 3 and result.get('structuralStatus') == 'INCONCLUSIVE'
                and not result.get('acceptedUnchangedObservations') for result in comparisons)
    valid = valid and all(any(f['ruleId'] == 'BG001' and f['severity'] == 'UNKNOWN' for f in evidence[key]['findings'])
                          for key in ('incompleteRemoval', 'controlledGraphOmission'))
    valid = valid and any('deploymentTarget:' in warning for warning in evidence['actualDeploymentMismatch']['coverageWarnings'])
    for key in ('actualSwiftVersionMismatch', 'controlledSwiftVersionMismatch'):
        if key in evidence:
            valid = valid and any('swift:' in warning for warning in evidence[key]['coverageWarnings'])
    print({key: value.get('exitCode') for key, value in evidence.items() if isinstance(value, dict)}, flush=True)
    return 0 if valid else 1


if __name__ == '__main__':
    raise SystemExit(main())
