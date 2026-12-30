#!/usr/bin/env python3
"""Evaluate pinned open-source KMP releases through real Native framework exports.

Reports distinguish build/extraction/fixture failures from observed Swift contracts.
Generated projects and all compiler output live under the requested output directory.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import platform
import shutil
import subprocess
import time

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
FRAMEWORK = Path("build/bin/iosSimulatorArm64/releaseFramework/ExternalProbe.framework")


def run_command(folder, name, command, timeout):
    print(f"{folder.name}: {name}", flush=True)
    started = time.monotonic()
    stdout_path = folder / f"{name}.stdout"
    stderr_path = folder / f"{name}.stderr"
    result = {"command": list(map(str, command)), "exitCode": None}
    with stdout_path.open("w") as stdout, stderr_path.open("w") as stderr:
        try:
            process = subprocess.run(command, cwd=folder, stdout=stdout, stderr=stderr, timeout=timeout)
            result["exitCode"] = process.returncode
        except (OSError, subprocess.TimeoutExpired) as exc:
            result["error"] = str(exc)
            stderr.write(f"Runner error: {exc}\n")
    result["elapsedSeconds"] = round(time.monotonic() - started, 3)
    return result


def make_project(folder, case, version, kotlin_version):
    folder.mkdir(parents=True)
    dependency = json.dumps(f"{case['coordinate']}:{version}")
    (folder / "settings.gradle.kts").write_text(
        'pluginManagement { repositories { gradlePluginPortal(); mavenCentral() } }\n'
        'dependencyResolutionManagement { repositories { mavenCentral() } }\n'
        'rootProject.name = "external-probe"\n'
    )
    (folder / "build.gradle.kts").write_text(
        f'''plugins {{ kotlin("multiplatform") version "{kotlin_version}" }}

kotlin {{
    iosSimulatorArm64 {{
        binaries.framework {{
            baseName = "ExternalProbe"
            isStatic = true
            export({dependency})
        }}
    }}
    sourceSets.commonMain.dependencies {{
        api({dependency})
    }}
}}
'''
    )
    source = folder / "src/commonMain/kotlin/Probe.kt"
    source.parent.mkdir(parents=True)
    source.write_text(
        "package bridgeguard.external\n\n"
        f"fun bridgeGuardProbe(value: {case['kotlinType']}): {case['kotlinType']} = value\n"
    )


def independent_swift_check(folder, name, framework, fixtures, timeout):
    """Independently establish that the module imports and the old source type-checks."""
    sdk = run_command(folder, name + "-sdk", ["xcrun", "--sdk", "iphonesimulator", "--show-sdk-path"], timeout)
    sdk_path = (folder / f"{name}-sdk.stdout").read_text().strip()
    if sdk["exitCode"] != 0 or not Path(sdk_path).is_dir():
        return {"sdk": sdk, "status": "INCONCLUSIVE"}
    import_source = folder / f"{name}-import.swift"
    import_source.write_text("import ExternalProbe\n")
    cache = folder / f"{name}-module-cache"
    args = ["xcrun", "swiftc", "-typecheck", "-target", "arm64-apple-ios15.0-simulator",
            "-sdk", sdk_path, "-F", framework.parent, "-module-cache-path", cache]
    imported = run_command(folder, name + "-import", [*args, import_source], timeout)
    if imported["exitCode"] != 0:
        return {"sdk": sdk, "import": imported, "status": "INCONCLUSIVE"}
    compiled = run_command(folder, name + "-contract", [*args, *sorted(fixtures.glob("*.swift"))], timeout)
    status = {0: "PASSED", 1: "FAILED"}.get(compiled["exitCode"], "INCONCLUSIVE")
    return {"sdk": sdk, "import": imported, "compile": compiled, "status": status}



def digester_comparison(folder, baseline, candidate, timeout):
    """Observe Apple's independent structural diagnostics on the exact same frameworks."""
    result = {"observation": "INCONCLUSIVE"}
    sdk = run_command(folder, "digester-sdk", ["xcrun", "--sdk", "iphonesimulator", "--show-sdk-path"], timeout)
    sdk_path = (folder / "digester-sdk.stdout").read_text().strip()
    result["sdk"] = sdk
    if sdk["exitCode"] != 0 or not Path(sdk_path).is_dir():
        return result
    dumps = []
    for side, framework in (("baseline", baseline), ("candidate", candidate)):
        digest = folder / f"{side}-digest.json"
        result[side] = run_command(folder, f"{side}-digester", [
            "xcrun", "swift-api-digester", "-dump-sdk", "-module", "ExternalProbe",
            "-target", "arm64-apple-ios15.0-simulator", "-sdk", sdk_path, "-F", framework.parent,
            "-module-cache-path", folder / f"{side}-digester-cache", "-o", digest,
        ], timeout)
        if result[side]["exitCode"] != 0 or not digest.is_file():
            return result
        dumps.append(digest)
    diagnostics = folder / "digester-diagnostics.txt"
    result["diagnose"] = run_command(folder, "digester-compare", [
        "xcrun", "swift-api-digester", "-diagnose-sdk", "-input-paths", dumps[0],
        "-input-paths", dumps[1], "-o", diagnostics,
    ], timeout)
    if result["diagnose"]["exitCode"] == 0 and diagnostics.is_file():
        result["observation"] = "OBSERVED"
        result["diagnostics"] = [line for line in diagnostics.read_text().splitlines()
                                 if line.strip() and not line.startswith("/*")]
    return result


def compare(folder, cli, name, old, new, fixtures, timeout):
    report_path = folder / f"{name}.json"
    result = run_command(folder, name, [
        cli, "check", "--old", old, "--new", new, "--fixtures", fixtures,
        "--format", "json", "--report", report_path,
    ], timeout)
    if not report_path.is_file():
        return {"commandResult": result, "observation": "INCONCLUSIVE", "reason": "No comparison report"}
    try:
        report = json.loads(report_path.read_text())
    except (ValueError, OSError) as exc:
        return {"commandResult": result, "observation": "INCONCLUSIVE", "reason": str(exc)}
    contract = (report.get("contracts") or {}).get("status")
    valid = (
        not report.get("extractionError")
        and result["exitCode"] in (0, 1, 3)
        and contract in ("PASSED", "CONFIRMED_INCOMPATIBILITY")
        and (contract != "CONFIRMED_INCOMPATIBILITY" or result["exitCode"] == 1)
    )
    return {
        "commandResult": result,
        "observation": "OBSERVED" if valid else "INCONCLUSIVE",
        "structuralStatus": report.get("structuralStatus"),
        "contractStatus": contract,
        "extractionError": report.get("extractionError"),
        "supportedDeclarations": {
            "baseline": len((report.get("baseline") or {}).get("declarations") or []),
            "candidate": len((report.get("candidate") or {}).get("declarations") or []),
        },
        "rules": [{"id": f.get("ruleId"), "severity": f.get("severity")} for f in report.get("findings", [])],
        "report": report_path.name,
    }


def extended_usage_probes(folder, case, cli, baseline, candidate, timeout):
    """Compile alternate usage patterns separately and validate their aggregate with BridgeGuard."""
    root = folder / "extended-usage"
    aggregate = root / "validated-fixtures"
    aggregate.mkdir(parents=True)
    result = {"probes": [], "observation": "INCONCLUSIVE"}
    candidate_statuses = []
    for index, probe in enumerate(case.get("extendedSwiftUsages", [])):
        probe_folder = root / probe["id"]
        fixtures = probe_folder / "swift-fixtures"
        fixtures.mkdir(parents=True)
        source = fixtures / f"Probe{index}.swift"
        source.write_text(
            "import ExternalProbe\n\n"
            f"func existingUsage{index}(_ value: {case['swiftType']}) {{\n"
            f"    {probe['swiftUsage']}\n"
            "}\n"
        )
        direct = {
            "baseline": independent_swift_check(probe_folder, "baseline-direct", baseline, fixtures, timeout),
            "candidate": independent_swift_check(probe_folder, "candidate-direct", candidate, fixtures, timeout),
        }
        observation = dict(probe, independentSwift=direct, observation="INCONCLUSIVE")
        if direct["baseline"]["status"] != "PASSED":
            observation["reason"] = "Baseline Swift usage did not compile; imported spelling or environment unverified"
        elif direct["candidate"]["status"] == "INCONCLUSIVE":
            observation["reason"] = "Candidate import or compilation could not be established"
        else:
            observation["observation"] = "OBSERVED"
            candidate_statuses.append(direct["candidate"]["status"])
            shutil.copyfile(source, aggregate / source.name)
        result["probes"].append(observation)
    if candidate_statuses:
        expected = "CONFIRMED_INCOMPATIBILITY" if "FAILED" in candidate_statuses else "PASSED"
        comparison = compare(root, cli, "aggregate", baseline, candidate, aggregate, timeout)
        result["comparison"] = comparison
        result["matchesIndependentCompiler"] = (
            comparison["observation"] == "OBSERVED" and comparison["contractStatus"] == expected
        )
        if result["matchesIndependentCompiler"] and len(candidate_statuses) == len(result["probes"]):
            result["observation"] = "OBSERVED"
    return result


def main():
    config = json.loads((HERE / "cases.json").read_text())
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gradle", type=Path, default=ROOT / "gradlew")
    parser.add_argument("--cli", type=Path, default=ROOT / "bridgeguard")
    parser.add_argument("--output", type=Path, required=True, help="Must not already exist")
    parser.add_argument("--case", action="append", choices=[c["id"] for c in config["cases"]])
    parser.add_argument("--include-regressions", action="store_true", help="Include additional documented upstream regression cases")
    parser.add_argument("--extended-usage", action="store_true", help="Compile additional unchanged Swift usage patterns")
    parser.add_argument("--include-large-library", action="store_true", help="Include the unverified Ktor client-core probe")
    parser.add_argument("--timeout", type=int, default=1200, help="Per-process timeout in seconds")
    parser.add_argument("--offline", action="store_true", help="Use locally cached Gradle dependencies")
    args = parser.parse_args()
    if args.timeout <= 0:
        parser.error("--timeout must be positive")
    gradle, cli = args.gradle.resolve(), args.cli.resolve()
    for command in (gradle, cli):
        if not command.is_file() or not os.access(command, os.X_OK):
            parser.error(f"Not an executable file: {command}")
    cases = [
        c for c in config["cases"]
        if (c["id"] in args.case if args.case else
            (args.include_regressions or not c.get("optionalRegression")) and
            (args.include_large_library or not c.get("optionalLargeLibrary")))
    ]
    out = args.output.resolve()
    out.mkdir(parents=True, exist_ok=False)
    evidence = {
        "schemaVersion": 1,
        "scope": "Pinned published external KMP libraries exported through independent local Kotlin/Native umbrella frameworks",
        "host": f"{platform.system()} {platform.machine()}",
        "kotlinVersion": config["kotlinVersion"],
        "target": config["target"],
        "extendedUsageRequested": args.extended_usage,
        "cases": [],
    }

    def save():
        (out / "results.json").write_text(json.dumps(evidence, indent=2) + "\n")

    evidence["toolchain"] = {
        "xcode": run_command(out, "xcode-version", ["xcodebuild", "-version"], args.timeout),
        "swift": run_command(out, "swift-version", ["xcrun", "swiftc", "--version"], args.timeout),
        "gradle": run_command(out, "gradle-version", [gradle, "--version"], args.timeout),
        "bridgeguard": run_command(out, "bridgeguard-version", [cli, "--version"], args.timeout),
    }
    save()
    for case in cases:
        folder = out / case["id"]
        folder.mkdir()
        record = dict(case)
        record.update({"observation": "INCONCLUSIVE", "builds": {}})
        evidence["cases"].append(record)
        fixtures = folder / "swift-fixtures"
        fixtures.mkdir()
        (fixtures / "ExternalContract.swift").write_text(
            "import ExternalProbe\n\n"
            f"func existingUsage(_ value: {case['swiftType']}) {{\n"
            f"    {case['swiftUsage']}\n"
            "}\n"
        )
        try:
            # Keep baseline and candidate build attempts independent even if one fails.
            for variant, version in (("baseline", case["baseline"]), ("candidate", case["candidate"])):
                project = folder / variant
                make_project(project, case, version, config["kotlinVersion"])
                command = [gradle, "--no-daemon", "--console=plain"]
                if args.offline:
                    command.append("--offline")
                result = run_command(project, "link", [
                    *command, "linkReleaseFrameworkIosSimulatorArm64"
                ], args.timeout)
                header = project / FRAMEWORK / "Headers/ExternalProbe.h"
                result["frameworkPresent"] = header.is_file()
                if header.is_file():
                    result["headerSha256"] = hashlib.sha256(header.read_bytes()).hexdigest()
                record["builds"][variant] = result
            if not all(b["exitCode"] == 0 and b["frameworkPresent"] for b in record["builds"].values()):
                record["reason"] = "One or both real framework builds did not succeed"
                continue
            baseline = folder / "baseline" / FRAMEWORK
            candidate = folder / "candidate" / FRAMEWORK
            record["digester"] = digester_comparison(folder, baseline, candidate, args.timeout)
            record["independentSwift"] = {
                "baseline": independent_swift_check(folder, "baseline-direct", baseline, fixtures, args.timeout),
                "candidate": independent_swift_check(folder, "candidate-direct", candidate, fixtures, args.timeout),
            }
            record["unchangedControl"] = compare(folder, cli, "unchanged", baseline, baseline, fixtures, args.timeout)
            record["comparison"] = compare(folder, cli, "upgrade", baseline, candidate, fixtures, args.timeout)
            control = record["unchangedControl"]
            upgrade = record["comparison"]
            if control["observation"] != "OBSERVED" or control["contractStatus"] != "PASSED":
                record["reason"] = "The unchanged baseline contract did not pass"
            elif upgrade["observation"] != "OBSERVED":
                record["reason"] = "Upgrade comparison did not produce a validated contract observation"
            else:
                independent = record["independentSwift"]
                if independent["baseline"]["status"] != "PASSED":
                    record["reason"] = "Independent baseline Swift contract did not pass"
                elif independent["candidate"]["status"] == "INCONCLUSIVE":
                    record["reason"] = "Independent candidate Swift import or compilation could not be established"
                else:
                    expected_by_compiler = {"PASSED": "PASSED", "FAILED": "CONFIRMED_INCOMPATIBILITY"}[independent["candidate"]["status"]]
                    record["matchesIndependentCompiler"] = expected_by_compiler == upgrade["contractStatus"]
                    if not record["matchesIndependentCompiler"]:
                        record["reason"] = "BridgeGuard and independent unchanged-source compilation disagree"
                    else:
                        record["observation"] = "OBSERVED"
                        expected = record["expectedContract"]
                        record["matchesHypothesis"] = None if expected is None else expected == upgrade["contractStatus"]
            if args.extended_usage:
                record["extendedUsage"] = extended_usage_probes(folder, case, cli, baseline, candidate, args.timeout)
        finally:
            save()
    observed = sum(c["observation"] == "OBSERVED" for c in evidence["cases"])
    projects = {c["project"] for c in evidence["cases"] if c["observation"] == "OBSERVED"}
    mismatches = sum(c.get("matchesHypothesis") is False for c in evidence["cases"])
    evidence["summary"] = {
        "caseCount": len(cases),
        "observedCases": observed,
        "observedExternalProjects": len(projects),
        "inconclusiveCases": len(cases) - observed,
        "hypothesisMismatches": mismatches,
        "digesterObservedCases": sum(c.get("digester", {}).get("observation") == "OBSERVED" for c in evidence["cases"]),
    }
    extended_inconclusive = 0
    if args.extended_usage:
        planned = sum(len(c.get("extendedSwiftUsages", [])) for c in cases)
        extended_observed = sum(
            p["observation"] == "OBSERVED"
            for c in evidence["cases"] for p in c.get("extendedUsage", {}).get("probes", [])
        )
        extended_inconclusive = sum(c.get("extendedUsage", {}).get("observation") != "OBSERVED" for c in evidence["cases"])
        evidence["summary"].update({
            "extendedUsagePlanned": planned,
            "extendedUsageObserved": extended_observed,
            "extendedUsageInconclusive": planned - extended_observed,
            "extendedCaseAggregatesInconclusive": extended_inconclusive,
        })
    save()
    print(json.dumps(evidence["summary"], indent=2), flush=True)
    print(f"Evidence: {out / 'results.json'}", flush=True)
    digester_inconclusive = evidence["summary"]["digesterObservedCases"] != len(cases)
    return 2 if observed != len(cases) or extended_inconclusive or digester_inconclusive else 1 if mismatches else 0


if __name__ == "__main__":
    raise SystemExit(main())
