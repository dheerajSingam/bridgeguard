from argparse import Namespace
from contextlib import redirect_stdout, redirect_stderr
import io
import sys
from unittest.mock import patch
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from run import API_PATH, HERE, SCENARIOS, Experiment


class KmpExperimentPreparationTest(unittest.TestCase):
    def test_all_scenario_source_mutations_are_isolated(self):
        with TemporaryDirectory() as temporary:
            runner = Experiment(Namespace(output=Path(temporary) / "results", gradle="gradle", scenario=None))
            source = (HERE / "project" / API_PATH).read_text()
            baseline = runner.prepare("baseline")
            self.assertEqual((baseline / API_PATH).read_text(), source)
            for name, scenario in SCENARIOS.items():
                with self.subTest(scenario=name):
                    candidate = runner.prepare(name)
                    expected = source
                    for before, after in scenario.get("replacements", []):
                        self.assertEqual(expected.count(before), 1)
                        expected = expected.replace(before, after)
                    self.assertEqual((candidate / API_PATH).read_text(), expected)
                    for relative, content in scenario.get("additionalFiles", {}).items():
                        self.assertEqual((candidate / relative).read_text(), content)
                    self.assertEqual((candidate / "build.gradle.kts").read_text(), (baseline / "build.gradle.kts").read_text())
            self.assertEqual((baseline / API_PATH).read_text(), source)
            self.assertEqual((HERE / "project" / API_PATH).read_text(), source)

    def test_live_output_and_exit_code_are_preserved(self):
        with TemporaryDirectory() as temporary:
            runner = Experiment(Namespace(output=Path(temporary) / "results", gradle="gradle", scenario=None))
            stdout, stderr = io.StringIO(), io.StringIO()
            with redirect_stdout(stdout), redirect_stderr(stderr):
                code = runner.run("sample", sys.executable, "-c", "import sys; print('progress', flush=True); print('warning', file=sys.stderr); sys.exit(7)", live=True)
            self.assertEqual(code, 7)
            self.assertIn("progress", stdout.getvalue())
            self.assertIn("warning", stderr.getvalue())
            self.assertEqual((runner.output / "logs/sample.stdout").read_text(), "progress\n")
            self.assertEqual((runner.output / "logs/sample.stderr").read_text(), "warning\n")
            self.assertEqual(runner.report["commands"]["sample"]["exitCode"], 7)

    def test_default_output_directories_are_unique(self):
        with TemporaryDirectory() as temporary:
            base = Path(temporary)
            (base / "swift").mkdir()
            (base / "swift/Consumer.swift").write_bytes((HERE / "swift/Consumer.swift").read_bytes())
            args = Namespace(output=None, gradle="gradle", scenario=None)
            with patch("run.HERE", base):
                first = Experiment(args)
                second = Experiment(args)
            self.assertNotEqual(first.output, second.output)
            self.assertTrue(first.output.is_dir() and second.output.is_dir())

    def test_interruption_is_recorded_before_propagation(self):
        with TemporaryDirectory() as temporary:
            runner = Experiment(Namespace(output=Path(temporary) / "results", gradle="gradle", scenario=None))
            with patch.object(runner, "run_live", side_effect=KeyboardInterrupt):
                with self.assertRaises(KeyboardInterrupt):
                    runner.run("interrupted", "gradle", live=True)
            self.assertEqual(runner.report["commands"]["interrupted"]["executionError"], "Interrupted by user")
            self.assertTrue((runner.output / "results.json").is_file())

    def test_prior_evidence_directory_is_preserved(self):
        with TemporaryDirectory() as temporary:
            output = Path(temporary) / "previous"
            output.mkdir()
            evidence = output / "results.json"
            evidence.write_text("previous evidence")
            with self.assertRaises(FileExistsError):
                Experiment(Namespace(output=output, gradle="gradle", scenario=None))
            self.assertEqual(evidence.read_text(), "previous evidence")


if __name__ == "__main__":
    unittest.main()
