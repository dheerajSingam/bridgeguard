#!/usr/bin/env python3
"""Package the captured KMP exported-name regression as a portable quick-start sample."""

import argparse
import hashlib
import io
from pathlib import Path
import zipfile


DIRECTORY = Path(__file__).resolve().parent
ROOT = DIRECTORY.parents[1]
EVIDENCE = ROOT / "fixtures/feasibility/evidence/kmp-exported-name"
ARCHIVE = DIRECTORY / "bridgeguard-sample.zip"
CHECKSUM = ARCHIVE.with_suffix(".zip.sha256")


def sample_files():
    files = {
        "README.md": DIRECTORY / "README.md",
        "LICENSE": ROOT / "LICENSE",
        "THIRD_PARTY_NOTICES.md": ROOT / "THIRD_PARTY_NOTICES.md",
        "baseline.json": EVIDENCE / "baseline-snapshot.json",
        "candidate.json": EVIDENCE / "candidate-snapshot.json",
        "sources/Consumer.swift": ROOT / "fixtures/feasibility/swift/Consumer.swift",
        "evidence/results.json": EVIDENCE / "results.json",
        "evidence/exported-name-swift-Consumer.stderr": (
            EVIDENCE / "logs/exported-name-swift-Consumer.stderr"
        ),
        "evidence/exported-name-abi-check.stdout": (
            EVIDENCE / "logs/exported-name-abi-check.stdout"
        ),
    }
    for destination, variant in (("baseline", "baseline"), ("candidate", "exported-name")):
        extraction = EVIDENCE / "extraction" / variant
        files[f"sources/{destination}/Api.kt"] = extraction / "Api.kt"
        for graph in sorted((extraction / "symbolgraph").glob("*.json")):
            files[f"graphs/{destination}/{graph.name}"] = graph
        for dump in sorted((EVIDENCE / "abi" / variant).glob("*.api")):
            files[f"evidence/abi/{destination}/{dump.name}"] = dump
    return files


def package():
    output = io.BytesIO()
    with zipfile.ZipFile(output, mode="w") as archive:
        for name, source in sorted(sample_files().items()):
            entry = zipfile.ZipInfo(
                f"bridgeguard-sample/{name}", date_time=(1980, 1, 1, 0, 0, 0)
            )
            entry.create_system = 3  # POSIX permissions
            entry.external_attr = 0o100644 << 16
            archive.writestr(
                entry, source.read_bytes(), compress_type=zipfile.ZIP_DEFLATED, compresslevel=9
            )
    return output.getvalue()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verify the tracked ZIP and checksum")
    arguments = parser.parse_args()

    data = package()
    digest = hashlib.sha256(data).hexdigest()
    checksum = f"{digest}  {ARCHIVE.name}\n".encode("ascii")
    if arguments.check:
        if not ARCHIVE.is_file() or ARCHIVE.read_bytes() != data:
            parser.exit(1, f"{ARCHIVE.name} is missing or stale. Regenerate with this script.\n")
        if not CHECKSUM.is_file() or CHECKSUM.read_bytes() != checksum:
            parser.exit(1, f"{CHECKSUM.name} is missing or stale. Regenerate with this script.\n")
        print(f"Verified {ARCHIVE.name} and its SHA-256.")
        return
    ARCHIVE.write_bytes(data)
    CHECKSUM.write_bytes(checksum)
    print(f"Packaged {ARCHIVE.name} ({len(data)} bytes), SHA-256 {digest}")


if __name__ == "__main__":
    main()
