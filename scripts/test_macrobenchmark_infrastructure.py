"""Protect the #1119 macrobenchmark / Baseline Profile infrastructure from silent rot.

The macrobenchmark module and the :app `benchmark` build type never run in pull-request CI
and are never published; they need a physical device and a generated profile. The only
automatic guard left is the compile step (`:macrobenchmark:assembleDevBenchmark`), and it
still succeeds after edits that break the properties #1119 depends on:

* the `benchmark` build type shares the Dev/Stable application id, so installing it could
  overwrite the owner's signed account (AGENTS.md forbids that);
* the `profileable` overlay disappears, so device metrics and the profile generator fail
  only when a human finally runs them;
* `profileinstaller` is dropped, so a generated profile is never installed;
* a scenario or its 5-run iteration count is lost, so an acceptance criterion silently
  stops being met.

These are static source invariants, deliberately not behavioural ones: the behaviour needs
the device this test exists to avoid. Run with:

    python3 -m unittest discover -s scripts -p 'test_*.py'
"""
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]
SETTINGS = ROOT / "settings.gradle.kts"
APP_GRADLE = ROOT / "app" / "build.gradle.kts"
CATALOG = ROOT / "gradle" / "libs.versions.toml"
BENCHMARK_MANIFEST = ROOT / "app" / "src" / "benchmark" / "AndroidManifest.xml"
CI_WORKFLOW = ROOT / ".github" / "workflows" / "android-release.yml"
MACROBENCHMARK_SRC = ROOT / "macrobenchmark" / "src" / "main" / "java" / "com" / "beykus" / "beygram" / "macrobenchmark"


def _read(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def _brace_block(source: str, opener: str) -> str:
    """Return the brace-balanced block that starts at `opener` (useful for Gradle DSL blocks).

    A tiny scanner is enough here: the blocks guarded below contain no braces inside string
    literals, and a wrong slice fails the assertions instead of passing them silently.
    """
    start = source.index(opener)
    brace = source.index("{", start)
    depth = 0
    for index in range(brace, len(source)):
        char = source[index]
        if char == "{":
            depth += 1
        elif char == "}":
            depth -= 1
            if depth == 0:
                return source[start:index + 1]
    raise AssertionError(f"Unbalanced block starting at {opener!r}")


class MacrobenchmarkInfrastructureTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.settings = _read(SETTINGS)
        cls.app = _read(APP_GRADLE)
        cls.catalog = _read(CATALOG)
        cls.ci = _read(CI_WORKFLOW)

    # -- module wiring -----------------------------------------------------

    def test_macrobenchmark_module_is_included(self):
        self.assertIn('include(":macrobenchmark")', self.settings)

    def test_ci_keeps_compiling_the_module(self):
        # A-18: the module was once absent from every PR build and its scenarios rotted.
        self.assertIn(":macrobenchmark:assembleDevBenchmark", self.ci)

    # -- benchmark build isolation and profileability ----------------------

    def test_benchmark_build_type_stays_release_like(self):
        block = _brace_block(self.app, 'create("benchmark")')
        self.assertIn('initWith(getByName("release"))', block)
        self.assertIn('signingConfig = signingConfigs.getByName("debug")', block)
        self.assertIn("isDebuggable = false", block)

    def test_benchmark_never_shares_the_product_application_id(self):
        # The single most dangerous regression: a shared id would install this debug-signed
        # build over Dev or Stable and destroy the owner's account.
        block = _brace_block(self.app, 'create("benchmark")')
        self.assertIn('applicationIdSuffix = ".benchmark"', block)

    def test_profileable_overlay_is_present(self):
        tree = ET.parse(BENCHMARK_MANIFEST)
        android = "{http://schemas.android.com/apk/res/android}"
        profileable = tree.getroot().find(f"application/profileable")
        self.assertIsNotNone(profileable, "benchmark manifest lost <profileable>")
        self.assertEqual("true", profileable.get(f"{android}shell"))
        self.assertEqual("true", profileable.get(f"{android}enabled"))

    def test_profileinstaller_is_a_runtime_dependency(self):
        self.assertIn("implementation(libs.androidx.profileinstaller)", self.app)

    # -- acceptance scenarios and the 5-run protocol -----------------------

    def test_startup_scenarios_exist_with_five_iterations(self):
        source = _read(MACROBENCHMARK_SRC / "StartupBenchmark.kt")
        self.assertIn("fun coldStartupNoCompilation()", source)
        self.assertIn("fun coldStartupWithBaselineProfile()", source)
        self.assertIn("StartupTimingMetric()", source)
        self.assertEqual("5", self._iterations(source))

    def test_navigation_and_scroll_scenarios_exist_with_five_iterations(self):
        source = _read(MACROBENCHMARK_SRC / "ChatNavigationBenchmark.kt")
        for scenario in ("openChatAndReturn", "scrollChatList", "scrollMessageHistory"):
            with self.subTest(scenario=scenario):
                self.assertIn(f"fun {scenario}()", source)
        self.assertIn("FrameTimingMetric()", source)
        self.assertEqual("5", self._iterations(source))

    def test_baseline_generator_stays_wired(self):
        source = _read(MACROBENCHMARK_SRC / "BaselineProfileGenerator.kt")
        self.assertIn("BaselineProfileRule()", source)
        self.assertIn("includeInStartupProfile = true", source)
        self.assertIn("generateBaselineProfile", source)

    def test_target_package_guard_rejects_product_packages(self):
        source = _read(MACROBENCHMARK_SRC / "Benchmarks.kt")
        self.assertIn('BENCHMARK_PACKAGE_SUFFIX = ".benchmark"', source)
        self.assertIn("endsWith(BENCHMARK_PACKAGE_SUFFIX)", source)
        self.assertIn("require(", source)

    @staticmethod
    def _iterations(source: str) -> str:
        match = re.search(r"const val ITERATIONS = (\d+)", source)
        if not match:
            raise AssertionError("ITERATIONS is no longer a constant integer")
        return match.group(1)


if __name__ == "__main__":
    unittest.main()
