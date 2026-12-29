#!/usr/bin/env python3
"""Actual Objective-C importer overload ambiguity control, separate from Kotlin producer cases."""
import argparse
import json
from pathlib import Path
import subprocess
import time

TARGET = 'arm64-apple-ios15.0-simulator'
HEADER = '''#import <Foundation/Foundation.h>
NS_ASSUME_NONNULL_BEGIN
@interface BGService : NSObject
- (NSString *)chooseString:(NSString * _Nullable)value NS_SWIFT_NAME(choose(value:));
%s
@end
NS_ASSUME_NONNULL_END
'''
EXTRA = '- (NSString *)chooseNumber:(NSNumber * _Nullable)value NS_SWIFT_NAME(choose(value:));'
IMPLEMENTATION = '''#import "OverloadKit.h"
@implementation BGService
- (NSString *)chooseString:(NSString *)value { return value ?: @""; }
%s
@end
'''
EXTRA_IMPL = '- (NSString *)chooseNumber:(NSNumber *)value { return value.stringValue ?: @""; }'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--cli', required=True, type=Path)
    args = parser.parse_args()
    output, cli = args.output.resolve(), args.cli.resolve()
    output.mkdir(parents=True, exist_ok=False)
    sdk = subprocess.check_output(['xcrun', '--sdk', 'iphonesimulator', '--show-sdk-path'], text=True).strip()
    results = {'schemaVersion': 1, 'scope': 'Authored Objective-C framework import experiment; no Kotlin producer or Kotlin ABI validator.',
               'swift': subprocess.check_output(['xcrun', 'swiftc', '--version'],text=True).strip(), 'target': TARGET, 'commands': {}}

    def run(name, command):
        start = time.monotonic()
        result = subprocess.run([str(arg) for arg in command], capture_output=True, text=True, timeout=300)
        (output / f'{name}.stdout').write_text(result.stdout)
        (output / f'{name}.stderr').write_text(result.stderr)
        results['commands'][name] = {'exitCode': result.returncode, 'seconds': round(time.monotonic() - start, 3),
                                     'diagnostics': result.stderr.replace(str(output), '<OUTPUT>').splitlines()}
        (output / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
        print(name, result.returncode, flush=True)
        return result.returncode

    for side, extension, impl in [('baseline', '', ''), ('candidate', EXTRA, EXTRA_IMPL)]:
        location = output / side
        framework = location / 'OverloadKit.framework'
        (framework / 'Headers').mkdir(parents=True)
        (framework / 'Modules').mkdir()
        (framework / 'Headers/OverloadKit.h').write_text(HEADER % extension)
        (framework / 'Modules/module.modulemap').write_text('framework module OverloadKit { umbrella header "OverloadKit.h" export * }\n')
        file = location / 'OverloadKit.m'
        file.write_text(IMPLEMENTATION % impl)
        if run(side + '-framework', ['xcrun', 'clang', '-target', TARGET, '-isysroot', sdk, '-fobjc-arc', '-dynamiclib',
                    '-framework', 'Foundation', '-I', framework / 'Headers', '-install_name', '@rpath/OverloadKit.framework/OverloadKit',
                    file, '-o', framework / 'OverloadKit']) != 0:
            return 2
        for pattern, expression in [('nil', 'value.choose(value: nil)'), ('typed', 'value.choose(value: "old")')]:
            fixture = output / 'fixtures' / pattern
            fixture.mkdir(parents=True, exist_ok=True)
            source = fixture / 'Consumer.swift'
            source.write_text(f'import OverloadKit\nfunc consume(_ value: BGService) -> String {{ {expression} }}\n')
            run(side + '-' + pattern, ['xcrun', 'swiftc', '-typecheck', '-target', TARGET, '-sdk', sdk, '-F', location,
                                        '-module-cache-path', location / 'cache', source])
        run(side + '-digester', ['xcrun', 'swift-api-digester', '-dump-sdk', '-abort-on-module-fail', '-module', 'OverloadKit',
                                 '-target', TARGET, '-sdk', sdk, '-F', location, '-module-cache-path', location / 'cache', '-o', location / 'digest.json'])
    run('digester-diagnose', ['xcrun', 'swift-api-digester', '-diagnose-sdk', '-input-paths', output / 'baseline/digest.json',
                              '-input-paths', output / 'candidate/digest.json', '-o', output / 'digester-diagnostics.txt'])
    for pattern in ['nil', 'typed']:
        report_path = output / f'bridgeguard-{pattern}.json'
        run(f'bridgeguard-{pattern}', [cli, 'check', '--old', output / 'baseline/OverloadKit.framework', '--new',
                output / 'candidate/OverloadKit.framework', '--fixtures', output / 'fixtures' / pattern, '--format', 'json', '--report', report_path])
        if report_path.is_file():
            report = json.loads(report_path.read_text())
            results[f'bridgeguard-{pattern}'] = {'structuralStatus': report['structuralStatus'], 'overallStatus': report['overallStatus'],
                'contractStatus': report['contracts']['status'], 'findings': [{'ruleId': finding['ruleId'], 'severity': finding['severity']} for finding in report['findings']]}
    if (output / 'digester-diagnostics.txt').exists():
        results['digesterDiagnostics'] = (output / 'digester-diagnostics.txt').read_text().splitlines()
    (output / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
    expected = {'baseline-nil': 0, 'baseline-typed': 0, 'candidate-nil': 1, 'candidate-typed': 0, 'bridgeguard-nil': 1, 'bridgeguard-typed': 3}
    return 0 if all(results['commands'][name]['exitCode'] == value for name, value in expected.items()) else 1


if __name__ == '__main__':
    raise SystemExit(main())
