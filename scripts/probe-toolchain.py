#!/usr/bin/env python3
"""Record diagnostic commands and their real outcomes without changing the host."""

import argparse
import json
import os
import platform
import shlex
import subprocess
import sys
from pathlib import Path


def run(argv):
    result = {"command": argv}
    try:
        process = subprocess.run(argv, capture_output=True, text=True, errors="replace", timeout=30)
        result.update(exitCode=process.returncode, stdout=process.stdout, stderr=process.stderr)
    except FileNotFoundError as error:
        result.update(exitCode=127, stdout="", stderr=str(error))
    except (OSError, subprocess.TimeoutExpired) as error:
        result.update(exitCode=126, stdout="", stderr=str(error))
    return result


def probe():
    commands = [
        ["uname", "-sm"],
        ["java", "-version"],
        ["gradle", "--version"],
        ["kotlinc", "-version"],
    ]
    if os.environ.get("JAVA_HOME"):
        commands.append([str(Path(os.environ["JAVA_HOME"]) / "bin" / "java"), "-version"])
    if platform.system() == "Darwin":
        commands.extend([
            ["sw_vers"],
            ["/usr/libexec/java_home", "-V"],
            ["xcode-select", "-p"],
            ["xcodebuild", "-version"],
            ["xcodebuild", "-showsdks"],
            ["xcrun", "swift", "--version"],
            ["xcrun", "clang", "--version"],
            ["xcrun", "--find", "swift-api-digester"],
            ["xcrun", "--find", "swift-symbolgraph-extract"],
            ["xcrun", "--sdk", "iphonesimulator", "--show-sdk-path"],
            ["xcrun", "--sdk", "iphonesimulator", "--show-sdk-version"],
        ])
    return {"platform": platform.system(), "architecture": platform.machine(),
            "commands": [run(command) for command in commands]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, help="Write JSON evidence to this file")
    args = parser.parse_args()
    report = probe()
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    for entry in report["commands"]:
        print(f"$ {shlex.join(entry['command'])} (exit {entry['exitCode']})")
        for stream in ("stdout", "stderr"):
            if entry[stream]:
                print(entry[stream], end="" if entry[stream].endswith("\n") else "\n")
    return 0 if all(entry["exitCode"] == 0 for entry in report["commands"]) else 1


if __name__ == "__main__":
    sys.exit(main())
