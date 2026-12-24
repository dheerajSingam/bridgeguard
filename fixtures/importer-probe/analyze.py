#!/usr/bin/env python3
"""Validate whether Swift symbol graphs preserve identity across a Swift rename."""

import argparse
import json
import sys
from pathlib import Path


def normalize_graphs(directory):
    """Collect compiler-provided symbol identities, names and declaration fragments."""
    graphs = sorted(directory.glob("*.symbols.json"))
    if not graphs:
        raise ValueError(f"No Swift symbol graphs found in {directory}")
    symbols = {}
    module = None
    for path in graphs:
        graph = json.loads(path.read_text(encoding="utf-8"))
        graph_module = graph["module"]["name"]
        if module is not None and module != graph_module:
            raise ValueError(f"Multiple modules in {directory}")
        module = graph_module
        for symbol in graph["symbols"]:
            identity = symbol["identifier"]["precise"]
            declaration = {
                "identity": identity,
                "kind": symbol["kind"]["identifier"],
                "name": symbol["names"]["title"],
                "declaration": "".join(fragment["spelling"] for fragment in symbol.get("declarationFragments", [])) or None,
            }
            if identity in symbols and symbols[identity] != declaration:
                raise ValueError(f"Conflicting symbol identity {identity}")
            symbols[identity] = declaration
    if not symbols:
        raise ValueError(f"Swift symbol graphs contain no declarations in {directory}")
    return {"module": module, "symbols": [symbols[identity] for identity in sorted(symbols)]}


def compare_exported_names(baseline, candidate):
    """Match only compiler-provided identities; classify no inferred renames."""
    if baseline["module"] != candidate["module"]:
        raise ValueError("Symbol graphs describe different modules")
    before = {symbol["identity"]: symbol for symbol in baseline["symbols"]}
    after = {symbol["identity"]: symbol for symbol in candidate["symbols"]}
    findings = []
    for identity in sorted(before.keys() & after.keys()):
        if before[identity]["name"] != after[identity]["name"]:
            findings.append({"change": "EXPORTED_NAME_CHANGED", "identity": identity,
                             "before": before[identity], "after": after[identity]})
    return {"matched": len(before.keys() & after.keys()), "removedIdentities": sorted(before.keys() - after.keys()),
            "addedIdentities": sorted(after.keys() - before.keys()), "nameChanges": findings}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", type=Path)
    parser.add_argument("candidate", type=Path)
    args = parser.parse_args()
    try:
        baseline = normalize_graphs(args.baseline)
        candidate = normalize_graphs(args.candidate)
        report = compare_exported_names(baseline, candidate)
    except (OSError, ValueError, KeyError, TypeError) as error:
        print(f"Inconclusive: {error}", file=sys.stderr)
        return 2
    print(json.dumps(report, indent=2))
    return 0 if report["nameChanges"] else 1


if __name__ == "__main__":
    sys.exit(main())
