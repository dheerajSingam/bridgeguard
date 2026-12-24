#!/usr/bin/env python3
"""Exercise Swift's Objective-C importer using a tiny header-only framework."""

import argparse
import json
import os
import shutil
import shlex
import time
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent
MODULE = "BridgeSample"
TARGETS = {"macos": ("macosx", "arm64-apple-macosx15.0"),
           "ios-simulator": ("iphonesimulator", "arm64-apple-ios15.0-simulator")}


def run(command, log, cwd, stdout_file=None):
    print("+", shlex.join(command), flush=True)
    started = time.monotonic()
    try:
        if stdout_file is None:
            process = subprocess.run(command, cwd=cwd, capture_output=True, text=True, errors="replace", timeout=180)
            stdout = process.stdout
        else:
            with stdout_file.open("w", encoding="utf-8") as output:
                process = subprocess.run(command, cwd=cwd, stdout=output, stderr=subprocess.PIPE, text=True, errors="replace", timeout=180)
            stdout = f"Written to {stdout_file.relative_to(cwd)} ({stdout_file.stat().st_size} bytes)"
        record = {"command": command, "exitCode": process.returncode, "stdout": stdout, "stderr": process.stderr}
    except (OSError, subprocess.TimeoutExpired) as exc:
        record = {"command": command, "exitCode": 126, "stdout": "", "stderr": str(exc)}
    record["elapsedSeconds"] = round(time.monotonic() - started, 3)
    log.append(record)
    print(f"  exit {record['exitCode']}", flush=True)
    if record["stderr"]:
        print(record["stderr"], end="\n", flush=True)
    return record


def descendants(node):
    yield node
    for child in node.get("inner", []):
        yield from descendants(child)


def summarize_ast(path, header):
    root = json.loads(path.read_text())
    contents = header.read_bytes()
    for node in descendants(root):
        if node.get("kind") == "ObjCInterfaceDecl" and node.get("name") == "BGUserService":
            methods = []
            for method in node.get("inner", []):
                if method.get("kind") == "ObjCMethodDecl":
                    attributes = []
                    for attribute in method.get("inner", []):
                        if attribute.get("kind") == "SwiftNameAttr":
                            span = attribute["range"]
                            start = span["begin"]["offset"]
                            end = span["end"]["offset"] + span["end"]["tokLen"]
                            attributes.append(contents[start:end].decode("utf-8"))
                    methods.append({"selector": method.get("name"), "swiftNameAttributes": attributes})
            return {"class": node["name"], "methods": methods}
    raise ValueError("AST contains no BGUserService interface")


def digester_declarations(node):
    if isinstance(node, dict):
        if node.get("printedName") and node.get("kind") in {"TypeDecl", "Function", "Constructor", "Var"}:
            yield {"name": node["printedName"], "kind": node["kind"], "usr": node.get("usr")}
        for child in node.values():
            yield from digester_declarations(child)
    elif isinstance(node, list):
        for child in node:
            yield from digester_declarations(child)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=ROOT / "out")
    parser.add_argument("--platform", choices=TARGETS, default="macos")
    args = parser.parse_args()
    sdk_name, target = TARGETS[args.platform]
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=False)
    log = []
    summary = {"target": target, "developerDir": os.environ.get("DEVELOPER_DIR"), "commands": log, "variants": {}}
    sdk_result = run(["xcrun", "--sdk", sdk_name, "--show-sdk-path"], log, output)
    run(["xcrun", "swiftc", "--version"], log, output)
    run(["xcrun", "clang", "--version"], log, output)
    if sdk_result["exitCode"] != 0:
        (output / "results.json").write_text(json.dumps(summary, indent=2) + "\n")
        return 2
    sdk = sdk_result["stdout"].strip()
    run(["xcrun", "--sdk", sdk_name, "--show-sdk-version"], log, output)
    for variant in ("baseline", "candidate"):
        directory = output / variant
        framework = directory / f"{MODULE}.framework"
        header = framework / "Headers" / f"{MODULE}.h"
        header.parent.mkdir(parents=True)
        shutil.copyfile(ROOT / variant / header.name, header)
        modules = framework / "Modules"
        modules.mkdir()
        (modules / "module.modulemap").write_text(f'framework module {MODULE} {{ umbrella header "{header.name}" export * }}\n')
        cache = directory / "swift-cache"
        cache.mkdir()
        shared = ["-sdk", sdk, "-target", target, "-F", str(directory)]
        fixture = str(ROOT / "swift" / "Consumer.swift")
        compiler = run(["xcrun", "swiftc", "-typecheck", *shared, "-module-cache-path", str(cache), fixture], log, output)
        digester_path = directory / "digester.json"
        digester = run(["xcrun", "swift-api-digester", "-dump-sdk", "-abort-on-module-fail", "-module", MODULE, *shared,
                        "-module-cache-path", str(cache), "-o", str(digester_path)], log, output)
        graphs = directory / "graphs"
        graphs.mkdir()
        symbolgraph = run(["xcrun", "swift-symbolgraph-extract", "-module-name", MODULE, *shared,
                           "-module-cache-path", str(cache), "-output-dir", str(graphs), "-minimum-access-level", "public"], log, output)
        ast_path = directory / "clang.json"
        ast = run(["xcrun", "clang", "-x", "objective-c", "-fsyntax-only", "-isysroot", sdk, "-target", target,
                   "-F", str(directory), "-Xclang", "-ast-dump=json", "-Xclang", "-ast-dump-filter=BGUserService", str(header)], log, output, stdout_file=ast_path)
        variant_result = {"typecheckExit": compiler["exitCode"], "digesterExit": digester["exitCode"],
                          "symbolgraphExit": symbolgraph["exitCode"], "clangExit": ast["exitCode"]}
        if digester["exitCode"] == 0 and digester_path.is_file():
            variant_result["digesterDeclarations"] = list(digester_declarations(json.loads(digester_path.read_text())))
        if symbolgraph["exitCode"] == 0:
            variant_result["symbols"] = [
                {"title": symbol["names"]["title"], "precise": symbol["identifier"]["precise"],
                 "kind": symbol["kind"]["identifier"], "declaration": "".join(fragment["spelling"] for fragment in symbol.get("declarationFragments", []))}
                for graph in sorted(graphs.glob("*.json")) for symbol in json.loads(graph.read_text())["symbols"]
            ]
        if ast["exitCode"] == 0:
            try:
                variant_result["clangDeclaration"] = summarize_ast(ast_path, header)
            except (KeyError, ValueError) as exc:
                variant_result["clangSummaryError"] = str(exc)
        summary["variants"][variant] = variant_result
    if all((output / variant / "digester.json").is_file() for variant in ("baseline", "candidate")):
        diagnosis = run(["xcrun", "swift-api-digester", "-diagnose-sdk", "-input-paths", str(output / "baseline" / "digester.json"),
                         "-input-paths", str(output / "candidate" / "digester.json"), "-compiler-style-diags"], log, output)
        summary["digesterDiagnosisExit"] = diagnosis["exitCode"]
    baseline = summary["variants"]["baseline"]
    candidate = summary["variants"]["candidate"]
    summary["expectedConsumerFailureObserved"] = (baseline["typecheckExit"] == 0 and candidate["typecheckExit"] != 0 and
        any("has no member 'lookup'" in item["stderr"] for item in log if item["command"][:3] == ["xcrun", "swiftc", "-typecheck"]))
    (output / "results.json").write_text(json.dumps(summary, indent=2) + "\n")
    return 0 if summary["expectedConsumerFailureObserved"] else 2


if __name__ == "__main__":
    sys.exit(main())
