#!/usr/bin/env python3
"""Adversarial verification output regression using the actual packaged CLI."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time

cli = str(Path(sys.argv[1]).resolve())


def run(work, *args):
    return subprocess.run([cli, *map(str, args)], cwd=work, capture_output=True, text=True)


with tempfile.TemporaryDirectory(prefix="bridgeguard-report-safety-") as temporary:
    work = Path(temporary)
    snapshot = {
        "schemaVersion": 1, "module": "Sample",
        "target": {"platform": "ios", "variant": "simulator", "architecture": "arm64"},
        "extraction": {"method": "test", "identityScheme": "test",
                       "completeKinds": ["CLASS", "PROTOCOL", "ENUM", "ENUM_CASE", "FUNCTION",
                                         "METHOD", "INITIALIZER", "PROPERTY", "STRUCT", "TYPE_ALIAS"],
                       "toolchain": {}},
        "declarations": [{"identity": "Sample.User", "kind": "CLASS", "name": "User",
                          "open": False, "availability": {"introduced": "15.0", "unavailable": False}}],
    }
    approved = work / "approved"
    approved.mkdir()
    baseline = approved / "baseline.json"
    candidate = work / "candidate.json"
    baseline.write_text(json.dumps(snapshot))
    shutil.copyfile(baseline, candidate)
    original = baseline.read_bytes()
    candidate_bytes = candidate.read_bytes()
    args = ["compare", "--baseline", baseline, "--candidate", candidate, "--format", "json"]
    (work / "directory-alias").symlink_to(approved, target_is_directory=True)
    (work / "file-alias").symlink_to(baseline)
    os.link(baseline, work / "hard-alias")
    for alias in (baseline, "approved/baseline.json", "approved/../approved/baseline.json",
                  "directory-alias/baseline.json", "file-alias", "hard-alias", candidate):
        result = run(work, *args, "--report", alias)
        assert result.returncode == 2, (alias, result.returncode, result.stdout, result.stderr)
        assert baseline.read_bytes() == original and candidate.read_bytes() == candidate_bytes
        assert json.loads(result.stdout)["policyVerdict"] == "ERROR"
    (work / "hard-alias").unlink()
    print("PASS baseline and candidate preserved for relative, absolute, symlink and hardlink aliases")

    report = work / "report.json"
    # A new verification succeeds before each failure: the earlier PASS must never survive.
    for failure in (
        ["check", "--old", work / "missing.framework", "--new", work / "candidate.framework"],
        ["compare", "--baseline", work / "missing.json", "--candidate", candidate],
        [*args[:-2], "--coverage", "bogus"],
        [*args[:-2], "--unknown-option", "bogus"],
        [*args[:-2], "--current-version", "1.0.0"],
        [*args[:-2], "--report", report],
        [*args[:-2], "--report", baseline],
        [*args[:-2], "--new-compiler-arg"],
    ):
        result = run(work, *args, "--report", report)
        assert result.returncode == 0, (result.stdout, result.stderr)
        assert json.loads(report.read_text())["policyVerdict"] == "PASS"
        result = run(work, *failure, "--format", "json", "--report", report)
        assert result.returncode == 2, (result.stdout, result.stderr)
        saved = json.loads(report.read_text())
        assert saved["policyVerdict"] == "ERROR" and saved["overallStatus"] == "EXECUTION_ERROR", saved
        assert saved["extractionError"], saved
        assert baseline.read_bytes() == original and candidate.read_bytes() == candidate_bytes
    print("PASS early artifact, baseline, option and version errors replace prior PASS")

    # Simulate interruption after report initialization, before a compiler probe finishes.
    if sys.platform == "darwin" and shutil.which("xcrun"):
        framework = work / "Sample.framework"
        (framework / "Headers").mkdir(parents=True)
        (framework / "Modules").mkdir()
        (framework / "Headers/Sample.h").write_text("#import <Foundation/Foundation.h>\n@interface BGUser : NSObject\n@end\n")
        (framework / "Modules/module.modulemap").write_text('framework module Sample { umbrella header "Sample.h" export * }\n')
        mock_bin = work / "mock-bin"
        mock_bin.mkdir()
        mock = mock_bin / "xcrun"
        mock.write_text("#!/bin/sh\nexec sleep 30\n")
        mock.chmod(0o755)
        env = dict(os.environ, PATH=str(mock_bin) + os.pathsep + os.environ["PATH"])
        assert run(work, *args, "--report", report).returncode == 0
        process = subprocess.Popen([cli, "check", "--old", str(framework), "--new", str(framework),
                                    "--format", "json", "--report", str(report)], cwd=work, env=env,
                                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            deadline = time.monotonic() + 15
            while time.monotonic() < deadline and process.poll() is None:
                try:
                    if json.loads(report.read_text())["policyVerdict"] == "ERROR":
                        break
                except (OSError, ValueError):
                    pass
                time.sleep(0.05)
            else:
                raise AssertionError("verification did not invalidate the previous PASS")
            # A second invocation targeting the same report must wait until the
            # current writer releases its lease, then write its own current failure.
            second = subprocess.Popen([cli, "check", "--old", str(work / "missing.framework"),
                                       "--new", str(work / "missing2.framework"), "--format", "json",
                                       "--report", str(report)], cwd=work,
                                      stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            try:
                time.sleep(0.3)
                assert second.poll() is None, "concurrent report writer did not wait"
                process.terminate()
                process.wait(timeout=15)
                assert second.wait(timeout=15) == 2
                assert json.loads(report.read_text())["policyVerdict"] == "ERROR"
                assert "Artifact directory not found" in json.loads(report.read_text())["extractionError"]
            finally:
                if second.poll() is None:
                    second.kill()
                    second.wait()
            print("PASS interrupted verification and serialized writers cannot leave prior PASS")
        finally:
            if process.poll() is None:
                process.kill()
                process.wait()
    else:
        print("SKIP live interruption probe (requires macOS)")
