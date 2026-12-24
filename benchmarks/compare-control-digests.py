#!/usr/bin/env python3
"""Measure Swift API Digester on previously built native benchmark controls."""
import argparse
import json
from pathlib import Path
import subprocess
import time


def run(folder, label, args):
    start = time.monotonic()
    process = subprocess.run(args, capture_output=True, text=True)
    (folder / f"{label}.stdout").write_text(process.stdout)
    (folder / f"{label}.stderr").write_text(process.stderr)
    return {"exitCode": process.returncode, "elapsedSeconds": round(time.monotonic() - start, 3)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--run", type=Path, required=True)
    output = parser.parse_args().run.resolve()
    results = json.loads((output / "results.json").read_text())
    sdk = subprocess.check_output(["xcrun", "--sdk", "iphonesimulator", "--show-sdk-path"], text=True).strip()
    comparisons = []
    for scenario in results["scenarios"]:
        name = scenario["scenario"]
        folder = output / name
        print(f"Digesting {name}", flush=True)
        digest = folder / "digest.json"
        record = {"scenario": name, "dump": run(folder, "digester", ["xcrun", "--sdk", "iphonesimulator", "swift-api-digester", "-dump-sdk", "-module", "Shared", "-target", results["target"], "-sdk", sdk, "-F", str(folder), "-module-cache-path", str(folder / "cache"), "-o", str(digest)])}
        if name != "baseline" and digest.is_file() and (output / "baseline/digest.json").is_file():
            diagnostics = folder / "digest-diagnostics.txt"
            record["compare"] = run(folder, "digester-compare", ["xcrun", "swift-api-digester", "-diagnose-sdk", "-input-paths", str(output / "baseline/digest.json"), "-input-paths", str(digest), "-o", str(diagnostics)])
            if diagnostics.is_file():
                record["diagnostics"] = diagnostics.read_text().splitlines()
        comparisons.append(record)
    (output / "digester-results.json").write_text(json.dumps({"schemaVersion": 1, "scenarios": comparisons}, indent=2) + "\n")
    return 0 if all(c["dump"]["exitCode"] == 0 and ("compare" not in c or c["compare"]["exitCode"] == 0) for c in comparisons) else 2


if __name__ == "__main__":
    raise SystemExit(main())
