#!/usr/bin/env python3
"""Build genuine Kotlin/Native static and dynamic XCFrameworks and a cinterop dependency."""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
import time

HERE = Path(__file__).resolve().parent
TARGET = 'arm64-apple-ios15.0-simulator'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--konanc', required=True, type=Path)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--source', required=True, type=Path, help='Kotlin source for the multi-slice XCFramework')
    args = parser.parse_args()
    compiler, source = args.konanc.resolve(), args.source.resolve()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    sdk = subprocess.check_output(['xcrun', '--sdk', 'iphonesimulator', '--show-sdk-path'], text=True).strip()
    results = {'schemaVersion': 1, 'scope': 'Actual framework build and dependency import experiment', 'commands': {}}

    def run(name, command):
        command = [str(arg) for arg in command]
        start = time.monotonic()
        process = subprocess.run(command, capture_output=True, text=True, timeout=300)
        (output / (name + '.stdout')).write_text(process.stdout)
        (output / (name + '.stderr')).write_text(process.stderr)
        results['commands'][name] = {'command': command, 'exitCode': process.returncode,
                                     'elapsedSeconds': round(time.monotonic() - start, 3)}
        (output / 'results.json').write_text(json.dumps(results, indent=2) + '\n')
        print(name, process.returncode, flush=True)
        return process.returncode == 0

    for target, name in [('ios_simulator_arm64', 'simulator'), ('ios_arm64', 'device')]:
        path = output / name
        path.mkdir()
        library = path / 'SharedKlib'
        if not run(name + '-klib', [compiler, '-p', 'library', '-target', target, '-Xmulti-platform',
                                    f'-Xcommon-sources={source}', '-module-name', 'Shared', '-o', library, source]):
            return 2
        for linkage in ('static', 'dynamic'):
            folder = path / linkage
            folder.mkdir()
            flags = ['-Xstatic-framework'] if linkage == 'static' else []
            if not run(name + '-' + linkage, [compiler, '-p', 'framework', '-target', target, '-opt',
                        *flags, f'-Xinclude={library}.klib', '-o', folder / 'Shared']):
                return 2
    for linkage in ('static', 'dynamic'):
        folder = output / linkage
        folder.mkdir()
        if not run(linkage + '-xcframework', ['xcodebuild', '-create-xcframework', '-framework',
                   output / 'simulator' / linkage / 'Shared.framework', '-framework',
                   output / 'device' / linkage / 'Shared.framework', '-output', folder / 'Shared.xcframework']):
            return 2
        run(linkage + '-file', ['file', output / 'simulator' / linkage / 'Shared.framework/Shared'])
        run(linkage + '-architecture', ['xcrun', 'lipo', '-info', output / 'simulator' / linkage / 'Shared.framework/Shared'])
    # Compile the same API separately for Intel simulator, then combine real
    # native object archives. The consumer target remains ARM64 simulator.
    x64 = output / 'simulator-x64'
    x64.mkdir()
    if not run('simulator-x64-klib', [compiler, '-p', 'library', '-target', 'ios_x64', '-Xmulti-platform',
                f'-Xcommon-sources={source}', '-module-name', 'Shared', '-o', x64 / 'SharedKlib', source]):
        return 2
    if not run('simulator-x64-static', [compiler, '-p', 'framework', '-target', 'ios_x64', '-opt',
                '-Xstatic-framework', f'-Xinclude={x64 / "SharedKlib.klib"}', '-o', x64 / 'Shared']):
        return 2
    universal = output / 'universal'
    framework = universal / 'Shared.framework'
    arm64 = output / 'simulator/static/Shared.framework'
    if (arm64 / 'Headers/Shared.h').read_bytes() != (x64 / 'Shared.framework/Headers/Shared.h').read_bytes():
        raise RuntimeError('Generated simulator headers differ between architectures')
    shutil.copytree(arm64, framework)
    if not run('universal-lipo', ['xcrun', 'lipo', '-create', arm64 / 'Shared',
                x64 / 'Shared.framework/Shared', '-output', framework / 'Shared']):
        return 2
    if not run('universal-xcframework', ['xcodebuild', '-create-xcframework', '-framework', framework,
                '-output', universal / 'Shared.xcframework']):
        return 2
    if not run('universal-architectures', ['xcrun', 'lipo', '-archs', framework / 'Shared']):
        return 2
    dependency = output / 'dependencies' / 'DependencyKit.framework'
    (dependency / 'Headers').mkdir(parents=True)
    (dependency / 'Modules').mkdir()
    shutil.copy(HERE / 'DependencyKit.h', dependency / 'Headers')
    (dependency / 'Modules/module.modulemap').write_text('framework module DependencyKit { umbrella header "DependencyKit.h" export * }\n')
    if not run('dependency-framework', ['xcrun', 'clang', '-target', TARGET, '-isysroot', sdk, '-fobjc-arc',
                '-dynamiclib', '-framework', 'Foundation', '-install_name', '@rpath/DependencyKit.framework/DependencyKit',
                HERE / 'DependencyKit.m', '-o', dependency / 'DependencyKit']):
        return 2
    definition = output / 'dependency.def'
    definition.write_text('language = Objective-C\nmodules = DependencyKit\npackage = dependencykit\n')
    library = output / 'DependencyInterop'
    if not run('cinterop', [compiler.with_name('cinterop'), '-def', definition, '-target', 'ios_simulator_arm64',
                '-compiler-option', f'-F{dependency.parent}', '-linker-option', f'-F{dependency.parent}',
                '-linker-option', '-framework', '-linker-option', 'DependencyKit', '-o', library]):
        return 2
    dependent = output / 'dependent'
    dependent.mkdir()
    if not run('dependent-framework', [compiler, '-p', 'framework', '-target', 'ios_simulator_arm64', '-opt',
                '-library', f'{library}.klib', '-linker-option', f'-F{dependency.parent}',
                '-linker-option', '-framework', '-linker-option', 'DependencyKit',
                '-o', dependent / 'Shared', HERE / 'Dependent.kt']):
        return 2
    fixtures = dependent / 'fixtures'
    fixtures.mkdir()
    shutil.copy(HERE / 'Consumer.swift', fixtures)
    for case, extra in [('with-dependency', ['-F', dependency.parent]), ('missing-dependency', [])]:
        run(case, ['xcrun', 'swiftc', '-typecheck', '-target', TARGET, '-sdk', sdk, '-F', dependent,
                   '-module-cache-path', output / (case + '-cache'), *extra, fixtures / 'Consumer.swift'])
    return 0 if results['commands']['with-dependency']['exitCode'] == 0 and results['commands']['missing-dependency']['exitCode'] != 0 else 2


if __name__ == '__main__':
    raise SystemExit(main())
