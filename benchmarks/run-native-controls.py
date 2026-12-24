#!/usr/bin/env python3
"""Build independent compatible-use controls with a cached Kotlin/Native compiler."""
import argparse
import json
from pathlib import Path
import subprocess
import time

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "fixtures/feasibility/project/src/commonMain/kotlin/bridgeguard/sample/Api.kt"
FIXTURES = ROOT / "fixtures/feasibility/swift"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--konanc", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--cli", type=Path, default=ROOT / "bridgeguard")
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    compiler = str(args.konanc.resolve())
    cli = str(args.cli.resolve())
    source = SOURCE.read_text()
    variants = {
        "baseline": source,
        "body-only": source.replace('fun visibleFeature(): String = "available"', 'fun visibleFeature(): String = "updated"'),
        "add-unrelated-class": source + "\nclass ExtraFeature(val enabled: Boolean)\n",
        "formatting": source.replace("class UserService {", "// Public service documentation.\nclass UserService {\n"),
    }
    sdk = subprocess.check_output(["xcrun", "--sdk", "iphonesimulator", "--show-sdk-path"], text=True).strip()
    target = "arm64-apple-ios15.0-simulator"
    evidence = {"schemaVersion": 1, "scope": "Known compatible usage controls; independent direct Kotlin/Native framework builds; no Kotlin ABI validator measurements", "target": target, "scenarios": []}

    def command(folder, label, argv):
        start = time.monotonic()
        print(f"{folder.name}: {label}", flush=True)
        result = subprocess.run(argv, capture_output=True, text=True)
        (folder / f"{label}.stdout").write_text(result.stdout)
        (folder / f"{label}.stderr").write_text(result.stderr)
        return {"exitCode": result.returncode, "elapsedSeconds": round(time.monotonic() - start, 3)}

    for name, variant in variants.items():
        folder = output / name
        folder.mkdir()
        record = {"scenario": name, "expectedConsumerStatus": "PASSED", "commands": {}}
        evidence["scenarios"].append(record)
        try:
            modified = folder / "Api.kt"
            modified.write_text(variant)
            library = folder / "SharedKlib"
            framework = folder / "Shared"
            commands = record["commands"]
            commands["klib"] = command(folder, "klib", [compiler, "-p", "library", "-target", "ios_simulator_arm64", "-Xmulti-platform", f"-Xcommon-sources={modified}", "-module-name", "Shared", "-o", str(library), str(modified)])
            if commands["klib"]["exitCode"] != 0:
                continue
            commands["framework"] = command(folder, "framework", [compiler, "-p", "framework", "-target", "ios_simulator_arm64", "-Xstatic-framework", "-opt", f"-Xinclude={library}.klib", "-o", str(framework)])
            if commands["framework"]["exitCode"] != 0:
                continue
            commands["consumer"] = command(folder, "consumer", ["xcrun", "swiftc", "-typecheck", "-target", target, "-sdk", sdk, "-F", str(folder), "-module-cache-path", str(folder / "cache"), *map(str, sorted(FIXTURES.glob("*.swift")))])
            if name != "baseline":
                base = output / "baseline/Shared.framework"
                candidate = folder / "Shared.framework"
                if not base.is_dir():
                    continue
                record["headerChanged"] = (base / "Headers/Shared.h").read_bytes() != (candidate / "Headers/Shared.h").read_bytes()
                report_path = folder / "report.json"
                commands["bridgeguard"] = command(folder, "bridgeguard", [cli, "check", "--old", str(base), "--new", str(candidate), "--fixtures", str(FIXTURES), "--format", "json", "--report", str(report_path)])
                if report_path.is_file():
                    report = json.loads(report_path.read_text())
                    record["structuralStatus"] = report.get("structuralStatus")
                    record["contractStatus"] = (report.get("contracts") or {}).get("status")
                    record["rules"] = [{"id": f["ruleId"], "severity": f["severity"]} for f in report["findings"]]
                    record["extractionError"] = report.get("extractionError")
        finally:
            (output / "results.json").write_text(json.dumps(evidence, indent=2) + "\n")
    valid = all(r["commands"].get("consumer", {}).get("exitCode") == 0 and (r["scenario"] == "baseline" or r.get("contractStatus") == "PASSED" and r.get("extractionError") is None) for r in evidence["scenarios"])
    return 0 if valid else 2


if __name__ == "__main__":
    raise SystemExit(main())
