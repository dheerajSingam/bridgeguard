import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from analyze import compare_exported_names, normalize_graphs


def symbol(identity, name):
    return {"identifier": {"precise": identity}, "kind": {"identifier": "swift.method"},
            "names": {"title": name}, "declarationFragments": [{"spelling": name}]}


class SymbolGraphExperimentTest(unittest.TestCase):
    def graph(self, parent, name, symbols):
        parent.mkdir(exist_ok=True)
        (parent / "Example.symbols.json").write_text(json.dumps({"module": {"name": name}, "symbols": symbols}))
        return normalize_graphs(parent)

    def test_same_identity_detects_rename_and_order_independent_normalization(self):
        with TemporaryDirectory() as root:
            directory = Path(root)
            before = self.graph(directory / "a", "Example", [symbol("second", "property"), symbol("first", "lookup(id:)")])
            ordered = self.graph(directory / "b", "Example", [symbol("first", "lookup(id:)"), symbol("second", "property")])
            self.assertEqual(before, ordered)
            candidate = self.graph(directory / "c", "Example", [symbol("first", "find(id:)"), symbol("second", "property")])
            result = compare_exported_names(before, candidate)
            self.assertEqual(result["matched"], 2)
            self.assertEqual([change["identity"] for change in result["nameChanges"]], ["first"])

    def test_unrelated_symbols_are_not_inferred_as_renames(self):
        with TemporaryDirectory() as root:
            directory = Path(root)
            before = self.graph(directory / "a", "Example", [symbol("first", "lookup(id:)")])
            after = self.graph(directory / "b", "Example", [symbol("second", "find(id:)")])
            result = compare_exported_names(before, after)
            self.assertEqual(result["nameChanges"], [])
            self.assertEqual(result["removedIdentities"], ["first"])
            self.assertEqual(result["addedIdentities"], ["second"])

    def test_conflicting_duplicate_identity_is_inconclusive(self):
        with TemporaryDirectory() as root:
            with self.assertRaisesRegex(ValueError, "Conflicting symbol identity"):
                self.graph(Path(root), "Example", [symbol("first", "lookup(id:)"), symbol("first", "find(id:)")])

    def test_empty_output_is_inconclusive(self):
        with TemporaryDirectory() as root:
            with self.assertRaisesRegex(ValueError, "no declarations"):
                self.graph(Path(root), "Example", [])


if __name__ == "__main__":
    unittest.main()
