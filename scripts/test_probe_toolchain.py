import importlib.util
from pathlib import Path
import sys
import unittest

spec = importlib.util.spec_from_file_location("probe_toolchain", Path(__file__).with_name("probe-toolchain.py"))
probe = importlib.util.module_from_spec(spec)
spec.loader.exec_module(probe)


class CommandEvidenceTest(unittest.TestCase):
    def test_captures_real_nonzero_exit_and_both_streams(self):
        command = [sys.executable, "-c", "import sys; print('out'); print('err', file=sys.stderr); sys.exit(7)"]
        result = probe.run(command)
        self.assertEqual(result["command"], command)
        self.assertEqual(result["exitCode"], 7)
        self.assertEqual(result["stdout"], "out\n")
        self.assertEqual(result["stderr"], "err\n")

    def test_missing_executable_is_recorded(self):
        result = probe.run(["/nonexistent/bridgeguard-test-compiler"])
        self.assertEqual(result["exitCode"], 127)
        self.assertTrue(result["stderr"])

    def test_preserves_path_with_spaces_as_one_argument(self):
        result = probe.run([sys.executable, "-c", "import sys; print(sys.argv[1])", "path with spaces"])
        self.assertEqual(result["exitCode"], 0)
        self.assertEqual(result["stdout"], "path with spaces\n")


if __name__ == "__main__":
    unittest.main()
