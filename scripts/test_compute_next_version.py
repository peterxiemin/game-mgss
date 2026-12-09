import importlib.util
import unittest
from pathlib import Path

MODULE_PATH = Path(__file__).resolve().parent / "compute-next-version.py"
SPEC = importlib.util.spec_from_file_location("compute_next_version", MODULE_PATH)
assert SPEC and SPEC.loader
mod = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(mod)


class ComputeNextVersionTest(unittest.TestCase):
    def test_parse_semver_and_version_code_monotonicity(self) -> None:
        self.assertEqual(mod.parse_semver("v1.0.0"), (1, 0, 0))
        self.assertEqual(mod.parse_semver("1.2"), (1, 2, 0))
        self.assertEqual(mod.compute_version_code(1, 0, 0), 10000)
        self.assertEqual(mod.compute_version_code(1, 0, 1), 10001)
        self.assertEqual(mod.compute_version_code(1, 1, 0), 10100)
        self.assertEqual(mod.compute_version_code(2, 0, 0), 20000)
        self.assertGreater(mod.compute_version_code(1, 0, 1), mod.compute_version_code(1, 0, 0))
        self.assertGreater(mod.compute_version_code(1, 1, 0), mod.compute_version_code(1, 0, 99))
        self.assertGreater(mod.compute_version_code(2, 0, 0), mod.compute_version_code(1, 99, 99))

    def test_detect_bump(self) -> None:
        self.assertEqual(mod.detect_bump(["fix: walk stride", "chore: docs"]), "patch")
        self.assertEqual(mod.detect_bump(["fix: typo", "feat(ui): new shop badge"]), "minor")
        self.assertEqual(mod.detect_bump(["feat!: drop legacy format"]), "major")
        self.assertEqual(mod.detect_bump(["fix: bug\n\nBREAKING CHANGE: reset prefs"]), "major")

    def test_bump_semver(self) -> None:
        self.assertEqual(mod.bump_semver(1, 0, 0, "patch"), (1, 0, 1))
        self.assertEqual(mod.bump_semver(1, 2, 3, "minor"), (1, 3, 0))
        self.assertEqual(mod.bump_semver(1, 2, 3, "major"), (2, 0, 0))


if __name__ == "__main__":
    unittest.main()
