#!/usr/bin/env python3
"""Run independently authored KMP fixtures motivated by published export regressions."""
import argparse
import concurrent.futures
import difflib
import json
from pathlib import Path
import shutil
import subprocess
import time

HERE = Path(__file__).resolve().parent
TARGET = "arm64-apple-ios15.0-simulator"


def redact(text, redactions):
    if text is None:
        return None
    for path, replacement in redactions:
        text = text.replace(str(path), replacement)
    return text


def execute(folder, label, argv, redactions, timeout=300):
    start = time.monotonic()
    argv = [str(arg) for arg in argv]
    try:
        result = subprocess.run(argv, capture_output=True, text=True, timeout=timeout)
        code, stdout, stderr = result.returncode, result.stdout, result.stderr
    except subprocess.TimeoutExpired as error:
        code = None
        stdout = (error.stdout or b"").decode(errors="replace") if isinstance(error.stdout, bytes) else error.stdout or ""
        stderr = "Command timed out after %s seconds" % timeout
    (folder / f"{label}.stdout").write_text(stdout)
    (folder / f"{label}.stderr").write_text(stderr)
    return {
        "command": [redact(x, redactions) for x in argv],
        "exitCode": code,
        "elapsedSeconds": round(time.monotonic() - start, 3),
        "stderr": redact(stderr, redactions).splitlines(),
    }


def scenario(item, compiler, cli, sdk, output):
    name = item["id"]
    folder = output / name
    folder.mkdir()
    source = HERE / name
    redactions = [(folder, "<SCENARIO>"), (HERE, "<FIXTURES>"), (compiler, "<KONANC>"), (cli, "<BRIDGEGUARD>"), (sdk, "<SDK>")]
    record = {"id": name, "source": item["source"], "expectedConsumer": item["expectedConsumer"],
              "status": "INCONCLUSIVE", "versions": {}}
    print(f"Building {name}", flush=True)
    for version in ("baseline", "candidate"):
        version_folder = folder / version
        version_folder.mkdir()
        kt = version_folder / "Api.kt"
        shutil.copyfile(source / f"{version}.kt", kt)
        library = version_folder / "SharedKlib"
        commands = record["versions"][version] = {}
        commands["klib"] = execute(version_folder, "klib", [
            compiler, "-p", "library", "-target", "ios_simulator_arm64", "-Xmulti-platform",
            f"-Xcommon-sources={kt}", "-module-name", "Shared", "-o", library, kt], redactions)
        if commands["klib"]["exitCode"] != 0:
            record["reason"] = f"{version} KLib failed"
            return record
        commands["framework"] = execute(version_folder, "framework", [
            compiler, "-p", "framework", "-target", "ios_simulator_arm64", "-Xstatic-framework", "-opt",
            f"-Xinclude={library}.klib", *item["frameworkArgs"], "-o", version_folder / "Shared"], redactions)
        if commands["framework"]["exitCode"] != 0:
            record["reason"] = f"{version} framework failed"
            return record
        import_file = version_folder / "Import.swift"
        import_file.write_text("import Shared\n")
        swift = ["xcrun", "swiftc", "-typecheck", "-target", TARGET, "-sdk", sdk, "-F", version_folder,
                 "-module-cache-path", version_folder / "cache"]
        commands["import"] = execute(version_folder, "import", [*swift, import_file], redactions)
        if commands["import"]["exitCode"] == 0:
            commands["consumer"] = execute(version_folder, "consumer", [*swift, source / "swift/Consumer.swift"], redactions)
        print(f"{name}/{version}: import {commands['import']['exitCode']} fixture {commands.get('consumer',{}).get('exitCode')}", flush=True)

    old, new = record["versions"]["baseline"], record["versions"]["candidate"]
    baseline_header = (folder / "baseline/Shared.framework/Headers/Shared.h").read_text()
    candidate_header = (folder / "candidate/Shared.framework/Headers/Shared.h").read_text()
    record["headerChanged"] = baseline_header != candidate_header
    record["headerDiff"] = list(difflib.unified_diff(baseline_header.splitlines(), candidate_header.splitlines(),
                                                   fromfile="baseline/Shared.h", tofile="candidate/Shared.h", lineterm=""))
    for control in item.get("controls", []):
        control_folder = folder / control["id"]
        control_folder.mkdir()
        library = folder / control["sourceVersion"] / "SharedKlib.klib"
        commands = record.setdefault("controls", {})[control["id"]] = {}
        commands["framework"] = execute(control_folder, "framework", [
            compiler, "-p", "framework", "-target", "ios_simulator_arm64", "-Xstatic-framework", "-opt",
            f"-Xinclude={library}", *control["frameworkArgs"], "-o", control_folder / "Shared"], redactions)
        if commands["framework"]["exitCode"] == 0:
            commands["consumer"] = execute(control_folder, "consumer", [
                "xcrun", "swiftc", "-typecheck", "-target", TARGET, "-sdk", sdk, "-F", control_folder,
                "-module-cache-path", control_folder / "cache", source / "swift/Consumer.swift"], redactions)
    if old["import"]["exitCode"] == 0 and old.get("consumer", {}).get("exitCode") == 0:
        if new["import"]["exitCode"] == 1:
            record["status"] = "CANDIDATE_IMPORT_FAILED"
        elif new["import"]["exitCode"] == 0:
            if new["consumer"]["exitCode"] == 0:
                record["status"] = "PASSED"
            elif new["consumer"]["exitCode"] == 1:
                record["status"] = "CONSUMER_FAILED"
            else:
                record["reason"] = "Candidate Swift consumer compiler did not return a normal exit code"
        else:
            record["reason"] = "Candidate Swift import compiler did not return a normal exit code"
    else:
        record["reason"] = "Baseline consumer did not compile"
    report = folder / "report.json"
    record["bridgeguard"] = execute(folder, "bridgeguard", [
        cli, "check", "--old", folder / "baseline/Shared.framework", "--new",
        folder / "candidate/Shared.framework", "--fixtures", source / "swift",
        "--format", "json", "--report", report], redactions, timeout=420)
    if report.is_file():
        data = json.loads(report.read_text())
        record["bridgeguard"].update({
            "structuralStatus": data.get("structuralStatus"),
            "contractStatus": (data.get("contracts") or {}).get("status"),
            "extractionError": redact(data.get("extractionError"), redactions),
            "rules": [{"id": f["ruleId"], "severity": f["severity"]} for f in data["findings"]],
        })
    print(f"{name}: {record['status']}, BridgeGuard {record['bridgeguard'].get('contractStatus')}", flush=True)
    return record


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--konanc", type=Path, required=True)
    parser.add_argument("--cli", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--jobs", type=int, default=2)
    parser.add_argument("--scenario", action="append", help="Run an identified scenario; repeat to select several")
    args = parser.parse_args()
    if args.jobs < 1:
        parser.error("--jobs must be positive")
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    sdk = subprocess.check_output(["xcrun", "--sdk", "iphonesimulator", "--show-sdk-path"], text=True).strip()
    items = json.loads((HERE / "scenarios.json").read_text())
    if args.scenario:
        known = {item["id"] for item in items}
        if not set(args.scenario) <= known:
            parser.error(f"Unknown scenario. Known choices: {sorted(known)}")
        items = [item for item in items if item["id"] in args.scenario]
    compiler, cli = args.konanc.resolve(), args.cli.resolve()
    result = {
        "schemaVersion": 1,
        "scope": "Independently authored minimal analogues of public Kotlin/Swift issue reports and release notes; not reruns of the historical releases.",
        "target": TARGET,
        "kotlinNative": subprocess.run([compiler, "-version"], capture_output=True, text=True, check=True).stderr.strip(),
        "xcode": subprocess.check_output(["xcodebuild", "-version"], text=True).strip(),
        "swift": subprocess.check_output(["xcrun", "swiftc", "--version"], text=True).strip(),
        "sdk": subprocess.check_output(["xcrun", "--sdk", "iphonesimulator", "--show-sdk-version"], text=True).strip(),
        "bridgeguard": subprocess.check_output([cli, "--version"], text=True).strip(),
        "scenarios": [],
    }
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.jobs) as pool:
        futures = [pool.submit(scenario, item, compiler, cli, sdk, output) for item in items]
        for future in concurrent.futures.as_completed(futures):
            result["scenarios"].append(future.result())
            result["scenarios"].sort(key=lambda x: x["id"])
            (output / "results.json").write_text(json.dumps(result, indent=2) + "\n")
    def validated(record):
        if any(commands.get("consumer", {}).get("exitCode") != 0 for commands in record.get("controls", {}).values()):
            return False
        status = record["status"]
        expected = record["expectedConsumer"]
        if expected != "probe" and status != {"break":"CONSUMER_FAILED", "pass":"PASSED"}[expected]:
            return False
        if status not in ("CONSUMER_FAILED", "PASSED", "CANDIDATE_IMPORT_FAILED"):
            return False
        actual = record["bridgeguard"].get("contractStatus")
        if status == "CANDIDATE_IMPORT_FAILED":
            return record["bridgeguard"]["exitCode"] == 2 and actual == "MODULE_IMPORT_FAILED"
        target_status = "CONFIRMED_INCOMPATIBILITY" if status == "CONSUMER_FAILED" else "PASSED"
        return actual == target_status and record["bridgeguard"].get("extractionError") is None
    return 0 if all(validated(record) for record in result["scenarios"]) else 1


if __name__ == "__main__":
    raise SystemExit(main())
