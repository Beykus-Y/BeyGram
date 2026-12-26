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


def _strip_comments(source: str) -> str:
    """Remove Kotlin/Gradle comments while leaving string literals byte-for-byte intact.

    A plain ``re.sub(r"//.*", ...)`` would also delete ``//`` inside a URL or a string and
    could unbalance quotes. This scanner copies normal, triple-quoted and character literals
    verbatim and only drops real ``//`` line and ``/* ... */`` block comments.
    """
    result = []
    index = 0
    length = len(source)
    while index < length:
        char = source[index]
        next_char = source[index + 1] if index + 1 < length else ""
        if source.startswith('"""', index):
            end = source.find('"""', index + 3)
            if end == -1:
                result.append(source[index:])
                break
            result.append(source[index:end + 3])
            index = end + 3
        elif char == '"':
            end = index + 1
            while end < length:
                if source[end] == "\\":
                    end += 2
                    continue
                if source[end] == '"':
                    end += 1
                    break
                end += 1
            result.append(source[index:end])
            index = end
        elif char == "'":
            end = index + 1
            while end < length:
                if source[end] == "\\":
                    end += 2
                    continue
                if source[end] == "'":
                    end += 1
                    break
                end += 1
            result.append(source[index:end])
            index = end
        elif char == "/" and next_char == "/":
            newline = source.find("\n", index)
            index = length if newline == -1 else newline
        elif char == "/" and next_char == "*":
            end = source.find("*/", index + 2)
            if end == -1:
                result.append(source[index:])
                break
            result.append("\n" * source.count("\n", index, end))
            index = end + 2
        else:
            result.append(char)
            index += 1
    return "".join(result)


def _call_blocks(source: str, name: str) -> list:
    """Return each balanced ``name(...)`` call, ignoring parentheses inside quoted strings.

    ``source`` should already have comments stripped; otherwise a commented-out call would be
    returned as if it were live code.
    """
    blocks = []
    search_from = 0
    while True:
        start = source.find(name, search_from)
        if start == -1:
            return blocks
        cursor = start + len(name)
        while cursor < len(source) and source[cursor].isspace():
            cursor += 1
        if cursor >= len(source) or source[cursor] != "(":
            search_from = start + len(name)
            continue
        depth = 0
        quote = ""
        escaped = False
        for index in range(cursor, len(source)):
            char = source[index]
            if quote:
                if escaped:
                    escaped = False
                elif char == "\\":
                    escaped = True
                elif char == quote:
                    quote = ""
                continue
            if char in ('"', "'"):
                quote = char
            elif char == "(":
                depth += 1
            elif char == ")":
                depth -= 1
                if depth == 0:
                    blocks.append(source[start:index + 1])
                    search_from = index + 1
                    break
        else:
            raise AssertionError(f"Unbalanced call to {name!r} at offset {start}")


def _measurement_problems(source: str, metric: str) -> list:
    """Return protocol violations for every ``measureRepeated`` block in a scenario file.

    The 5-run rule lives in the ``ITERATIONS`` constant, but only an actual
    ``iterations = ITERATIONS`` argument inside each measured block applies it. A hardcoded
    ``iterations = 1`` next to an unused constant must be reported, not ignored.
    """
    blocks = _call_blocks(_strip_comments(source), "measureRepeated")
    if not blocks:
        return ["no measureRepeated(...) call found"]
    problems = []
    for number, block in enumerate(blocks, 1):
        if "iterations = ITERATIONS" not in block:
            problems.append(
                f"measureRepeated #{number}: iterations is not assigned from ITERATIONS"
            )
        if f"metrics = listOf({metric}())" not in block:
            problems.append(
                f"measureRepeated #{number}: metrics does not configure {metric}()"
            )
        if re.search(r"iterations\s*=\s*\d+", block):
            problems.append(
                f"measureRepeated #{number}: iterations is a hardcoded number"
            )
    return problems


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
        # build over Dev or Stable and destroy the owner's account. Comments are stripped so a
        # commented-out assignment cannot satisfy the isolation guard.
        block = _brace_block(self.app, 'create("benchmark")')
        self.assertIn(
            'applicationIdSuffix = ".benchmark"',
            _strip_comments(block),
            "the benchmark build must set its own applicationIdSuffix in code, not only in a comment",
        )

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
        # The constant is unused unless every measured block assigns it and keeps the metric.
        self.assertEqual([], _measurement_problems(source, "StartupTimingMetric"))

    def test_navigation_and_scroll_scenarios_exist_with_five_iterations(self):
        source = _read(MACROBENCHMARK_SRC / "ChatNavigationBenchmark.kt")
        for scenario in ("openChatAndReturn", "scrollChatList", "scrollMessageHistory"):
            with self.subTest(scenario=scenario):
                self.assertIn(f"fun {scenario}()", source)
        self.assertIn("FrameTimingMetric()", source)
        self.assertEqual("5", self._iterations(source))
        self.assertEqual([], _measurement_problems(source, "FrameTimingMetric"))

    # -- regression controls for the comment-aware guards ------------------

    def test_commented_application_id_suffix_is_not_accepted(self):
        # P2 control: the old assertIn matched this commented line and passed.
        source = (
            'create("benchmark") {\n'
            '    // applicationIdSuffix = ".benchmark"\n'
            '}\n'
        )
        block = _brace_block(source, 'create("benchmark")')
        self.assertNotIn(
            'applicationIdSuffix = ".benchmark"',
            _strip_comments(block),
            "a commented applicationIdSuffix must not satisfy the isolation guard",
        )

    def test_comment_stripping_preserves_string_literals(self):
        source = (
            'val marker = "applicationIdSuffix = \\".benchmark\\""\n'
            '// applicationIdSuffix = ".benchmark"\n'
            'val scheme = "https://example.test/*not-a-comment*/"\n'
        )
        stripped = _strip_comments(source)
        self.assertIn('"applicationIdSuffix = \\".benchmark\\""', stripped)
        self.assertIn('"https://example.test/*not-a-comment*/"', stripped)
        self.assertNotIn("// applicationIdSuffix", stripped)

    def test_hardcoded_iterations_in_measure_block_are_rejected(self):
        # P2 control: an unused ITERATIONS constant used to hide a hardcoded iterations = 1.
        source = """
class FakeBenchmark {
    @Test
    fun scenario() = benchmarkRule.measureRepeated(
        packageName = packageName,
        metrics = listOf(StartupTimingMetric()),
        iterations = 1,
    ) { }

    private companion object {
        const val ITERATIONS = 5
    }
}
"""
        problems = _measurement_problems(source, "StartupTimingMetric")
        self.assertTrue(any("hardcoded" in problem for problem in problems), problems)
        self.assertTrue(any("ITERATIONS" in problem for problem in problems), problems)

    def test_baseline_generator_stays_wired(self):
        source = _read(MACROBENCHMARK_SRC / "BaselineProfileGenerator.kt")
        self.assertIn("BaselineProfileRule()", source)
        self.assertIn("includeInStartupProfile = true", source)
        self.assertIn("generateBaselineProfile", source)

    def test_account_free_fixture_stays_in_dev_benchmark_and_shell_only(self):
        components = (
            "com.beykus.beygram.benchmarkfixture.ChatProfileFixtureActivity",
            "com.beykus.beygram.benchmarkfixture.ContactsTabBenchmarkActivity",
        )
        app_src = ROOT / "app" / "src"
        fixture = ET.fromstring(_read(app_src / "devBenchmark" / "AndroidManifest.xml"))
        activities = fixture.findall("application/activity")
        namespace = "{http://schemas.android.com/apk/res/android}"
        self.assertCountEqual(
            components,
            [activity.get(f"{namespace}name") for activity in activities],
        )
        self.assertFalse(fixture.findall("application/activity-alias"))
        for activity in activities:
            self.assertEqual("true", activity.get(f"{namespace}exported"))
            self.assertEqual("android.permission.DUMP", activity.get(f"{namespace}permission"))
            self.assertFalse(activity.findall("intent-filter"))
        for manifest in app_src.glob("*/AndroidManifest.xml"):
            if manifest.parent.name != "devBenchmark":
                for component in components:
                    self.assertNotIn(component, _read(manifest))

    def test_synthetic_profile_is_not_a_startup_profile_or_auto_copied(self):
        source = _strip_comments(_read(MACROBENCHMARK_SRC / "BaselineProfileGenerator.kt"))
        self.assertIn("check(openFirstChat()", source)
        self.assertIn('scrollUntilFirstHidden("bg_profile_chat_list", "bg_profile_chat_1")', source)
        self.assertIn('scrollUntilFirstHidden("bg_profile_history", "bg_profile_message_1")', source)
        self.assertIn("includeInStartupProfile = false", source)
        self.assertIn("Lcom/beykus/beygram/benchmarkfixture/", source)
        script = _read(ROOT / "scripts" / "baseline-profile.ps1")
        self.assertIn("BaselineProfileGenerator#generateBaselineProfile", script)
        self.assertIn("testInstrumentationRunnerArguments.targetPackage=$targetPackage", script)
        self.assertIn("Name -notmatch 'synthetic-chat'", script)
        self.assertIn("assets/dexopt/baseline.profm", script)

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
