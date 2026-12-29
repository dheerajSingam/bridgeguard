"""Portable regression checks for the evaluation runner's observation boundaries."""
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import run


class ExternalRunnerTest(unittest.TestCase):
    def test_confirmed_regression_requires_failing_cli_exit(self):
        with tempfile.TemporaryDirectory() as path:
            folder = Path(path)
            for cli_exit, expected in ((1, 'OBSERVED'), (0, 'INCONCLUSIVE')):
                with self.subTest(cli_exit=cli_exit):
                    def command(_, name, args, timeout):
                        Path(args[-1]).write_text(json.dumps({
                            'structuralStatus': 'BREAKING',
                            'contracts': {'status': 'CONFIRMED_INCOMPATIBILITY'},
                        }))
                        return {'exitCode': cli_exit}
                    with patch.object(run, 'run_command', side_effect=command):
                        comparison = run.compare(folder, 'cli', 'test', 'old', 'new', 'fixtures', 15)
                    self.assertEqual(comparison['observation'], expected)

    def test_only_valid_baseline_probes_participate_in_aggregate(self):
        case = {'swiftType': 'Service', 'extendedSwiftUsages': [
            {'id': 'pass', 'swiftUsage': '_ = value.kept()'},
            {'id': 'break', 'swiftUsage': '_ = value.removed()'},
            {'id': 'invalid-baseline', 'swiftUsage': '_ = value.unknown()'},
        ]}
        statuses = iter(['PASSED', 'PASSED', 'PASSED', 'FAILED', 'FAILED', 'FAILED'])
        def direct(*args, **kwargs):
            return {'status': next(statuses)}
        def compare(_, cli, name, old, new, fixtures, timeout):
            files = sorted(fixtures.glob('*.swift'))
            self.assertEqual([file.name for file in files], ['Probe0.swift', 'Probe1.swift'])
            self.assertIn('func existingUsage0', files[0].read_text())
            self.assertIn('func existingUsage1', files[1].read_text())
            return {'observation': 'OBSERVED', 'contractStatus': 'CONFIRMED_INCOMPATIBILITY'}
        with tempfile.TemporaryDirectory() as path:
            with patch.object(run, 'independent_swift_check', side_effect=direct), patch.object(run, 'compare', side_effect=compare):
                result = run.extended_usage_probes(Path(path), case, 'cli', 'old', 'new', 15)
        self.assertEqual([p['observation'] for p in result['probes']], ['OBSERVED', 'OBSERVED', 'INCONCLUSIVE'])
        self.assertTrue(result['matchesIndependentCompiler'])
        self.assertEqual(result['observation'], 'INCONCLUSIVE')


if __name__ == '__main__':
    unittest.main()
