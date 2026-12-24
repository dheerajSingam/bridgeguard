#!/usr/bin/env python3
"""Reproduce the Swift export experiments and preserve actual tool output."""

import argparse
import codecs
import hashlib
import json
import os
import platform
import re
import shutil
import subprocess
import sys
import tempfile
import time
from pathlib import Path


HERE = Path(__file__).resolve().parent
TARGET = "arm64-apple-ios15.0-simulator"
FRAMEWORK_PATH = Path("build/bin/iosSimulatorArm64/releaseFramework/Shared.framework")
API_PATH = Path("src/commonMain/kotlin/bridgeguard/sample/Api.kt")
SCENARIOS = json.loads((HERE / "variants/scenarios.json").read_text())


class Experiment:
    def __init__(self, args):
        if args.output is None:
            parent = HERE / "build"
            parent.mkdir(parents=True, exist_ok=True)
            stamp = time.strftime("%Y%m%d-%H%M%S")
            self.output = Path(tempfile.mkdtemp(prefix=f"terminal-run-{stamp}-", dir=parent))
        else:
            self.output = args.output.resolve()
            self.output.mkdir(parents=True, exist_ok=False)
        (self.output / "logs").mkdir()
        self.gradle = args.gradle
        if os.path.sep in self.gradle:
            self.gradle = str(Path(self.gradle).resolve())
        self.scenarios = args.scenario or list(SCENARIOS)
        self.report = {
            "target": TARGET,
            "kotlinVersion": "2.3.21",
            "expectedGradleVersion": "8.14.3",
            "consumerSha256": hashlib.sha256(
                (HERE / "swift/Consumer.swift").read_bytes()
            ).hexdigest(),
            "commands": {},
            "scenarios": {},
            "status": "INCONCLUSIVE",
        }

    def run(self, name, *command, cwd=HERE, live=False):
        command = list(map(str, command))
        stdout = self.output / "logs" / (name + ".stdout")
        stderr = self.output / "logs" / (name + ".stderr")
        print(f"[{name}] {subprocess.list2cmdline(command)}", flush=True)
        started = time.monotonic()
        error = None
        interrupted = False
        with stdout.open("wb") as out, stderr.open("wb") as err:
            try:
                if live:
                    code = self.run_live(command, cwd, out, err, stdout, stderr, name)
                else:
                    result = subprocess.run(command, cwd=cwd, stdout=out, stderr=err)
                    code = result.returncode
            except KeyboardInterrupt:
                code = None
                error = "Interrupted by user"
                interrupted = True
            except OSError as exc:
                code = None
                error = str(exc)
                err.write((error + "\n").encode())
        record = {
            "command": command,
            "cwd": str(cwd),
            "exitCode": code,
            "elapsedSeconds": round(time.monotonic() - started, 3),
            "stdout": str(stdout.relative_to(self.output)),
            "stderr": str(stderr.relative_to(self.output)),
        }
        if error:
            record["executionError"] = error
        self.report["commands"][name] = record
        self.save()
        print(f"  exit={code}; {record['stdout']}; {record['stderr']}", flush=True)
        if interrupted:
            raise KeyboardInterrupt
        return code

    def run_live(self, command, cwd, out, err, stdout, stderr, name):
        """Show Gradle's live log output without copying large compiler dumps to the terminal."""
        process = subprocess.Popen(command, cwd=cwd, stdout=out, stderr=err)
        started = time.monotonic()
        last_notice = started
        with stdout.open("rb") as out_reader, stderr.open("rb") as err_reader:
            streams = (
                (out_reader, sys.stdout, codecs.getincrementaldecoder("utf-8")(errors="replace")),
                (err_reader, sys.stderr, codecs.getincrementaldecoder("utf-8")(errors="replace")),
            )
            def display(final=False):
                received = False
                for reader, destination, decoder in streams:
                    data = reader.read()
                    message = decoder.decode(data, final=final)
                    if message:
                        destination.write(message)
                        destination.flush()
                        received = True
                return received
            try:
                while True:
                    try:
                        code = process.wait(timeout=0.5)
                    except subprocess.TimeoutExpired:
                        code = None
                    if display(final=code is not None):
                        last_notice = time.monotonic()
                    if code is not None:
                        return code
                    now = time.monotonic()
                    if now - last_notice >= 15:
                        print(f"[{name}] Still running ({int(now - started)}s). {self.download_progress()}", flush=True)
                        last_notice = now
            except KeyboardInterrupt:
                if process.poll() is None:
                    process.terminate()
                    try:
                        process.wait(timeout=5)
                    except subprocess.TimeoutExpired:
                        process.kill()
                        process.wait()
                display(final=True)
                raise

    @staticmethod
    def download_progress():
        konan = Path(os.environ.get("KONAN_DATA_DIR", Path.home() / ".konan"))
        partials = []
        for file in sorted((konan / "dependencies" / "cache").glob("*.part")):
            try:
                partials.append(f"{file.name}: {file.stat().st_size / (1024 * 1024):.1f} MiB downloaded")
            except OSError:
                continue
        return "; ".join(partials) if partials else "Gradle may be compiling or resolving first-run dependencies."

    def save(self):
        (self.output / "results.json").write_text(
            json.dumps(self.report, indent=2, sort_keys=True) + "\n"
        )

    def stdout(self, name):
        return (self.output / self.report["commands"][name]["stdout"]).read_text(
            errors="replace"
        )

    def preflight(self):
        java = str(Path(os.environ["JAVA_HOME"]) / "bin/java") if "JAVA_HOME" in os.environ else "java"
        self.run("uname", "uname", "-a")
        self.run("macos-version", "sw_vers")
        java_code = self.run("java-version", java, "-version")
        gradle_code = self.run("gradle-version", self.gradle, "--version")
        self.run("xcode-version", "xcodebuild", "-version")
        xcode_code = self.run("xcode-sdks", "xcodebuild", "-showsdks")
        swift_code = self.run("swift-version", "xcrun", "--sdk", "iphonesimulator", "swiftc", "--version")
        self.run("clang-version", "xcrun", "--sdk", "iphonesimulator", "clang", "--version")
        sdk_code = self.run("simulator-sdk", "xcrun", "--sdk", "iphonesimulator", "--show-sdk-path")
        for tool in ("clang", "swift-api-digester", "swift-symbolgraph-extract"):
            self.run("find-" + tool, "xcrun", "--find", tool)
        ready = (
            platform.system() == "Darwin"
            and all(code == 0 for code in (java_code, gradle_code, xcode_code, swift_code, sdk_code))
        )
        sdk = self.stdout("simulator-sdk").strip() if sdk_code == 0 else ""
        if ready and not Path(sdk).is_dir():
            ready = False
        self.report["preflight"] = {"ready": ready, "sdk": sdk or None}
        self.save()
        return ready

    def gradle_task(self, name, project, task):
        return self.run(name, self.gradle, "--no-daemon", "--console=plain", "-p", project, task, live=True)

    def prepare(self, variant):
        project = self.output / "projects" / variant
        shutil.copytree(HERE / "project", project)
        if variant != "baseline":
            scenario = SCENARIOS[variant]
            source_path = project / API_PATH
            source = source_path.read_text()
            for before, after in scenario.get("replacements", []):
                if source.count(before) != 1:
                    raise ValueError(f"Scenario {variant}: expected exactly one occurrence of {before!r}")
                source = source.replace(before, after)
            source_path.write_text(source)
            for relative_path, content in scenario.get("additionalFiles", {}).items():
                path = project / relative_path
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(content)
        return project

    def compiler_probes(self, variant, framework):
        destination = self.output / "extraction" / variant
        destination.mkdir(parents=True)
        graph = destination / "symbolgraph"
        graph.mkdir()
        sdk = self.report["preflight"]["sdk"]
        search = ["-target", TARGET, "-sdk", sdk, "-F", framework.parent]
        for fixture in ("ImportOnly", "Consumer"):
            cache = destination / ("cache-" + fixture)
            self.run(
                variant + "-swift-" + fixture, "xcrun", "--sdk", "iphonesimulator", "swiftc",
                "-typecheck", *search, "-module-cache-path", cache, HERE / "swift" / (fixture + ".swift")
            )
        self.run(
            variant + "-digester", "xcrun", "--sdk", "iphonesimulator", "swift-api-digester",
            "-dump-sdk", "-module", "Shared", *search, "-module-cache-path", destination / "cache-digester",
            "-o", destination / "digester.json"
        )
        self.run(
            variant + "-symbolgraph", "xcrun", "--sdk", "iphonesimulator", "swift-symbolgraph-extract",
            "-module-name", "Shared", "-minimum-access-level", "public", *search,
            "-module-cache-path", destination / "cache-symbolgraph", "-output-dir", graph
        )
        header = framework / "Headers/Shared.h"
        shutil.copy2(header, destination / "Shared.h")
        self.run(
            variant + "-clang-ast", "xcrun", "--sdk", "iphonesimulator", "clang",
            "-x", "objective-c-header", "-target", TARGET, "-isysroot", sdk,
            "-F", framework.parent, "-fmodules",
            "-fmodules-cache-path=" + str(destination / "cache-clang"),
            "-fsyntax-only", "-Xclang", "-ast-dump=json", header
        )
        self.report["scenarios"][variant]["swiftInterfaces"] = [
            str(path.relative_to(framework)) for path in sorted(framework.rglob("*.swiftinterface"))
        ]
        self.save()

    def build(self, variant, project):
        code = self.gradle_task(variant + "-framework", project, "linkReleaseFrameworkIosSimulatorArm64")
        framework = project / FRAMEWORK_PATH
        if code == 0 and all(path.is_file() for path in (
            framework / "Headers/Shared.h", framework / "Shared", framework / "Modules/module.modulemap"
        )):
            return framework
        return None

    def code(self, name):
        return self.report["commands"].get(name, {}).get("exitCode")

    def execute(self):
        baseline = self.prepare("baseline")
        self.report["scenarios"]["baseline"] = {"status": "INCONCLUSIVE"}
        framework = self.build("baseline", baseline)
        if framework:
            self.compiler_probes("baseline", framework)
        baseline_update = self.gradle_task("baseline-abi-update", baseline, "updateKotlinAbi")
        baseline_dump = baseline / "api"
        has_dump = baseline_dump.is_dir() and any(p.is_file() and p.stat().st_size for p in baseline_dump.rglob("*"))
        if baseline_update == 0 and has_dump:
            self.gradle_task("baseline-abi-check", baseline, "checkKotlinAbi")
        baseline_ok = (
            framework is not None and baseline_update == 0 and has_dump
            and self.code("baseline-abi-check") == 0
            and self.code("baseline-swift-ImportOnly") == 0
            and self.code("baseline-swift-Consumer") == 0
        )
        self.report["scenarios"]["baseline"]["status"] = "VERIFIED" if baseline_ok else "INCONCLUSIVE"
        if not baseline_ok:
            return 2

        gaps = []
        incomplete = False
        for variant in self.scenarios:
            self.report["scenarios"][variant] = {
                "description": SCENARIOS[variant]["description"],
                "status": "INCONCLUSIVE",
            }
            candidate = self.prepare(variant)
            shutil.copytree(baseline_dump, candidate / "api")
            candidate_framework = self.build(variant, candidate)
            if candidate_framework:
                self.compiler_probes(variant, candidate_framework)
            check = self.gradle_task(variant + "-abi-check", candidate, "checkKotlinAbi")
            update = self.gradle_task(variant + "-abi-update", candidate, "updateKotlinAbi")
            candidate_dump = candidate / "api"
            candidate_has_dump = candidate_dump.is_dir() and any(
                p.is_file() and p.stat().st_size for p in candidate_dump.rglob("*")
            )
            abi_diff = None
            if update == 0 and candidate_has_dump:
                abi_diff = self.run(variant + "-abi-diff", "diff", "-ru", baseline_dump, candidate_dump)
            if candidate_framework:
                extracted = self.output / "extraction"
                self.run(
                    variant + "-header-diff", "diff", "-u",
                    extracted / "baseline/Shared.h", extracted / variant / "Shared.h"
                )
                baseline_json = extracted / "baseline/digester.json"
                candidate_json = extracted / variant / "digester.json"
                if (
                    self.code("baseline-digester") == 0 and self.code(variant + "-digester") == 0
                    and baseline_json.is_file() and candidate_json.is_file()
                ):
                    self.run(
                        variant + "-digester-compare", "xcrun", "swift-api-digester",
                        "-diagnose-sdk", "-input-paths", baseline_json, "-input-paths", candidate_json,
                        "-o", extracted / variant / "digester-diagnostics.txt"
                    )
            compiler_exit = self.code(variant + "-swift-Consumer")
            import_ok = self.code(variant + "-swift-ImportOnly") == 0
            consumer_error = False
            if compiler_exit == 1:
                stderr = self.output / self.report["commands"][variant + "-swift-Consumer"]["stderr"]
                consumer_error = any(
                    int(match.group(1)) > 1
                    for match in re.finditer(
                        r"Consumer\.swift:(\d+):\d+: error:",
                        stderr.read_text(errors="replace"),
                    )
                )
            abi_equal = check == 0 and abi_diff == 0
            abi_difference = check not in (None, 0) and abi_diff == 1
            if import_ok and consumer_error and abi_equal:
                status = "ABI_GAP_REPRODUCED"
                gaps.append(variant)
            elif import_ok and consumer_error and abi_difference:
                status = "CONSUMER_FAILURE_AND_ABI_DIFFERENCE"
            elif import_ok and compiler_exit == 0 and (abi_equal or abi_difference):
                status = "CONSUMER_TYPECHECK_PASSED"
            else:
                status = "INCONCLUSIVE"
                incomplete = True
            self.report["scenarios"][variant].update({
                "status": status,
                "abiCheckExit": check,
                "abiDiffExit": abi_diff,
                "consumerTypecheckExit": compiler_exit,
                "importSucceeded": import_ok,
            })
            self.save()

        self.report["gaps"] = gaps
        if incomplete:
            self.report["status"] = "INCONCLUSIVE"
            return 2
        if gaps:
            self.report["status"] = "ABI_GAP_REPRODUCED"
            return 0
        self.report["status"] = "ABI_GAP_NOT_REPRODUCED"
        return 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gradle", default=os.environ.get("GRADLE_BIN", "gradle"),
                        help="Gradle 8.14.3 executable or absolute wrapper path")
    parser.add_argument("--output", type=Path, help="New directory for artifacts and logs (default: unique timestamped directory under build/)")
    parser.add_argument("--scenario", choices=list(SCENARIOS), action="append",
                        help="Select one or more scenarios (default: all)")
    parser.add_argument("--preflight-only", action="store_true")
    args = parser.parse_args()
    try:
        experiment = Experiment(args)
    except FileExistsError:
        parser.error("--output must be a new directory to preserve prior results; omit --output to create one automatically")
    print(f"Run directory: {experiment.output}", flush=True)
    try:
        if not experiment.preflight():
            experiment.report["reason"] = "Required Java, Gradle or Apple tooling unavailable"
            return 2
        if args.preflight_only:
            experiment.report["status"] = "PREFLIGHT_PASSED"
            return 0
        return experiment.execute()
    except KeyboardInterrupt:
        experiment.report["status"] = "INCONCLUSIVE"
        experiment.report["reason"] = "Interrupted by user; earlier command logs remain available"
        print("\nExperiment interrupted. Rerun without --output to preserve the prior evidence and create a new run.", file=sys.stderr)
        return 130
    finally:
        experiment.save()
        print(f"Results: {experiment.output / 'results.json'}")


if __name__ == "__main__":
    sys.exit(main())
