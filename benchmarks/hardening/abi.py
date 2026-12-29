#!/usr/bin/env python3
"""Run actual Kotlin Gradle ABI validation against each isolated authored mutation."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import time

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
TEMPLATE = ROOT / 'fixtures/feasibility/project'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--gradle', type=Path, default=ROOT / 'gradlew')
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--case', action='append')
    parser.add_argument('--offline', action='store_true')
    args = parser.parse_args()
    cases = json.loads((HERE / 'cases.json').read_text())
    if args.case:
        if not set(args.case).issubset({case['id'] for case in cases}):
            parser.error('Unknown matrix case')
        cases = [case for case in cases if case['id'] in args.case]
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    project = output / 'project'
    source = project / 'src/commonMain/kotlin/Api.kt'
    source.parent.mkdir(parents=True)
    for name in ('settings.gradle.kts', 'build.gradle.kts'):
        shutil.copyfile(TEMPLATE / name, project / name)
    baseline = (HERE / 'Baseline.kt').read_text()
    source.write_text(baseline)
    results = {'schemaVersion': 1, 'scope': 'Actual Kotlin Gradle ABI validator on authored source changes; Kotlin ABI is distinct from Swift import compatibility.',
               'kotlinVersion': '2.3.21', 'scenarios': [{'id': case['id'], 'status': 'NOT_RUN'} for case in cases]}

    def save():
        (output / 'results.json').write_text(json.dumps(results, indent=2) + '\n')

    def run(name, task):
        command = [str(args.gradle.resolve()), '-p', str(project), '--no-daemon', '--console=plain']
        if args.offline:
            command.append('--offline')
        command.append(task)
        start = time.monotonic()
        try:
            process = subprocess.run(command, capture_output=True, text=True, timeout=600)
            code, stdout, stderr = process.returncode, process.stdout, process.stderr
        except (subprocess.TimeoutExpired, OSError) as error:
            code, stdout, stderr = None, '', str(error)
        (output / f'{name}.stdout').write_text(stdout)
        (output / f'{name}.stderr').write_text(stderr)
        return {'command': command, 'exitCode': code, 'elapsedSeconds': round(time.monotonic() - start, 3)}, stdout + stderr

    def fingerprints(directory):
        return {str(path.relative_to(directory)): hashlib.sha256(path.read_bytes()).hexdigest()
                for path in sorted(directory.rglob('*')) if path.is_file()}

    results['baselineUpdate'], _ = run('baseline-update', 'updateKotlinAbi')
    save()
    if results['baselineUpdate']['exitCode'] != 0:
        results['blockedReason'] = 'Baseline Gradle ABI update failed; no candidate ABI verdict can be established. Inspect baseline-update logs.'
        save()
        return 2
    approved = fingerprints(project / 'api')
    results['approvedDumpSha256'] = approved
    if not approved:
        results['blockedReason'] = 'No approved ABI dump was produced.'
        save()
        return 2
    shutil.copytree(project / 'api', output / 'approved-api')
    results['baselineCheck'], _ = run('baseline-check', 'checkKotlinAbi')
    save()
    if results['baselineCheck']['exitCode'] != 0:
        results['blockedReason'] = 'Baseline check failed; candidate comparisons were skipped.'
        save()
        return 2
    for case, record in zip(cases, results['scenarios']):
        replacement = case['replacement']
        if baseline.count(replacement['old']) != 1:
            raise ValueError(f"{case['id']}: expected exactly one baseline replacement")
        changed = baseline.replace(replacement['old'], replacement['new'])
        (output / f"{case['id']}.kt").write_text(changed)
        source.write_text(changed)
        record['check'], diagnostics = run(case['id'], 'checkKotlinAbi')
        if record['check']['exitCode'] == 0:
            record['status'] = 'UNCHANGED_ABI'
        elif '<<<ABI has changed>>>' in diagnostics and "Execution failed for task ':checkKotlinAbi'" in diagnostics:
            record['status'] = 'CHANGED_ABI'
        else:
            record['status'] = 'INCONCLUSIVE'
        record['approvedDumpPreserved'] = fingerprints(project / 'api') == approved
        print(case['id'], record['status'], flush=True)
        save()
        if not record['approvedDumpPreserved']:
            raise RuntimeError('The approved ABI reference was modified during a check')
    return 2 if any(record['status'] == 'INCONCLUSIVE' for record in results['scenarios']) else 0


if __name__ == '__main__':
    raise SystemExit(main())
