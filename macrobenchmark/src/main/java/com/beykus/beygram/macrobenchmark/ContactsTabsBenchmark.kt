package com.beykus.beygram.macrobenchmark

import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityWindowInfo
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real BeyGramAppContent and ContactsScreen, with deterministic local responses in a separate package. */
@LargeTest
@RunWith(AndroidJUnit4::class)
class ContactsTabsBenchmark {
    @get:Rule val benchmark = MacrobenchmarkRule()
    private val target = Benchmarks.targetPackage().also {
        require(it == "com.beykus.beygram.dev.benchmark")
    }
    private var previousIdleTimeout = 0L

    @Before
    fun doNotWaitForAnimationsBeforeObservingProgress() {
        val config = Configurator.getInstance()
        previousIdleTimeout = config.waitForIdleTimeout
        // The spinner and outgoing tab may animate. Waiting for global idle would miss short visible progress.
        config.setWaitForIdleTimeout(0L)
    }

    @After
    fun restoreIdleTimeout() {
        Configurator.getInstance().setWaitForIdleTimeout(previousIdleTimeout)
    }

    /** Single route smoke for diagnosing UI automation. This is not a frame benchmark. */
    @Test
    fun routeSmoke() {
        val ui = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val case = "routeSmoke"
        var stage = "launch"
        try {
            launchFunctionalFixture(case)
            stage = "chats"
            ui.captureRoute(stage)
            repeat(4) { visit ->
                val label = if (visit == 0) "cold" else "warm"
                stage = label + visit
                ui.selectTab("Contacts")
                ui.requireVisible(page("Contacts"))
                ui.waitForSettledContacts()
                ui.captureRoute(stage)
                Log.i(UI_TAG, "smoke=" + label + " visit=" + visit + " outcome=pass atMs=" + SystemClock.elapsedRealtime())
                if (visit < 3) {
                    stage = "settings" + visit
                    ui.selectTab("Settings")
                    ui.requireVisible(settingsReady())
                    ui.requireGone(page("Contacts"))
                    if (visit == 0) ui.captureRoute(stage)
                }
            }
        } catch (failure: Throwable) {
            ui.captureRoute("failed-" + stage)
            Log.e(UI_TAG, "route smoke failed at=" + stage + " package=" + ui.currentPackageName, failure)
            throw failure
        }
    }

    private fun UiDevice.captureRoute(stage: String) {
        try {
            val root = checkNotNull(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir"))
            val output = File(root)
            output.mkdirs()
            dumpWindowHierarchy(File(output, "contacts-route-" + stage + ".xml"))
            check(takeScreenshot(File(output, "contacts-route-" + stage + ".png")))
        } catch (failure: Exception) {
            Log.w(UI_TAG, "Could not capture QA route stage=" + stage, failure)
        }
    }

    @Test
    fun coldContactsPreDraw() {
        repeat(COLD_PROBE_ITERATIONS) { visit ->
            val ui = launchFunctionalFixture("coldPredraw")
            val candidates = ui.findObjects(By.text("Contacts")).ifEmpty { ui.findObjects(By.desc("Contacts")) }
            val tab = checkNotNull(candidates.maxByOrNull { it.visibleBounds.bottom })
            Log.i(UI_TAG, "cold=tap visit=" + visit + " atMs=" + SystemClock.elapsedRealtime())
            tab.click()
            // Don't inspect the window with UIAutomator until the fixture's real first row could have drawn.
            SystemClock.sleep(1_800L)
            ui.waitForSettledContacts()
            Log.i(UI_TAG, "cold=end visit=" + visit + " atMs=" + SystemClock.elapsedRealtime())
        }
    }

    @Test
    fun firstContacts() = benchmark.measureRepeated(
        packageName = target, metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.None(), iterations = ITERATIONS,
        setupBlock = { launchAppFromChats() },
    ) {
        device.sampleContacts("first")
    }

    @Test
    fun warmReturnToContacts() = benchmark.measureRepeated(
        packageName = target, metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.None(), iterations = ITERATIONS,
        setupBlock = {
            launchAppFromChats()
            device.selectTab("Contacts")
            device.waitForSettledContacts()
            device.selectTab("Settings")
            device.requireVisible(settingsReady())
            device.requireGone(page("Contacts"))
        },
    ) {
        device.sampleContacts("warm")
    }

    @Test
    fun explicitRetryAfterFirstLoadError() {
        val ui = launchFunctionalFixture("failFirst")
        ui.selectTab("Contacts")
        ui.requireVisible(By.text("Retry"))
        ui.requireGone(contactContent())
        checkNotNull(ui.findObject(By.text("Retry"))).click()
        ui.waitForSettledContacts()
        Log.i(UI_TAG, "functional=retry outcome=pass atMs=" + SystemClock.elapsedRealtime())
    }

    @Test
    fun leavingDuringFirstLoadAllowsNextVisitToComplete() {
        val ui = launchFunctionalFixture("cancelFirst")
        ui.selectTab("Contacts")
        ui.requireVisible(contactProgress())
        ui.selectTab("Settings")
        ui.requireVisible(settingsReady())
        ui.requireGone(page("Contacts"))
        // Give the outgoing AnimatedContent page one frame to dispose before tapping back.
        SystemClock.sleep(120L)
        ui.selectTab("Contacts")
        ui.waitForSettledContacts()
        Log.i(UI_TAG, "functional=cancelReturn outcome=pass atMs=" + SystemClock.elapsedRealtime())
    }

    @Test
    fun warmReturnPreservesScrollAndBack() {
        val ui = launchFunctionalFixture("scroll")
        ui.selectTab("Contacts")
        ui.waitForSettledContacts()
        val list = checkNotNull(ui.findObject(page("Contacts").hasDescendant(By.scrollable(true))))
            .findObject(By.scrollable(true))
            ?: error("No scrolling list in the production Contacts page")
        list.setGestureMargin(ui.displayWidth / 5)
        repeat(2) { list.scroll(Direction.DOWN, 0.8f) }
        ui.requireGone(page("Contacts").hasDescendant(By.text("Alpha Fixture 000")))
        ui.requireVisible(contactContent())
        ui.selectTab("Settings")
        ui.requireVisible(settingsReady())
        ui.requireGone(page("Contacts"))
        ui.selectTab("Contacts")
        ui.waitForSettledContacts()
        check(!ui.hasObject(By.text("Alpha Fixture 000"))) { "Returning from Settings lost Contacts scroll." }
        ui.pressBack()
        ui.requireVisible(chatsReady())
        Log.i(UI_TAG, "functional=scrollBack outcome=pass atMs=" + SystemClock.elapsedRealtime())
    }

    @Test
    fun productionContactsStateDoesNotCrossAccountScope() {
        val ui = launchFunctionalFixture("accountScope", opensChats = false)
        ui.requireVisible(By.text("Account A fixture contact"))
        check(!ui.hasObject(By.text("Account B fixture contact")))
        checkNotNull(ui.findObject(By.text("Switch to local account B"))).click()
        ui.requireGone(By.text("Account A fixture contact"))
        ui.requireVisible(By.text("Account B fixture contact"))
        check(!ui.hasObject(By.text("Account A fixture contact")))
        Log.i(UI_TAG, "functional=accountScope outcome=pass atMs=" + SystemClock.elapsedRealtime())
    }

    /** Ensure old success cannot redirect the real app host after replacing the legacy session. */
    @Test
    fun sameSlotReauthRejectsLateOpen() {
        val ui = launchFunctionalFixture("ownerOpen")
        ui.selectTab("Contacts")
        ui.waitForSettledContacts()
        checkNotNull(ui.findObject(By.text(CONTACT))).click()
        ui.assertReplacementContacts("ownerOpen")
    }

    @Test
    fun sameSlotReauthRejectsLateMutationRefresh() {
        val ui = submitMutationAndStartReplacement()
        try {
            ui.assertReplacementContacts("ownerMutation")
        } catch (failure: Throwable) {
            ui.captureRoute("ownerMutation-failure")
            throw failure
        }
    }

    /** Diagnostic control on the original DEV SHA; never close another session's dialog to see its list. */
    @Test
    fun observeBaselineDialogAfterSameSlotReuse() {
        val ui = submitMutationAndStartReplacement()
        try {
            ui.returnToReplacementContacts()
            val modal = By.text("New contact")
            val initiallyRestored = ui.wait(Until.hasObject(modal), 3_000L)
            SystemClock.sleep(4_000L)
            val terminal = if (ui.hasObject(modal)) "restored" else {
                ui.requireVisible(replacementContact())
                "closed"
            }
            ui.captureRoute("ownerMutation-baseline-terminal")
            Log.i(UI_TAG, "baselineOwnerMutation outcome=pass initialModal=" + initiallyRestored +
                " terminalModal=" + terminal + " atMs=" + SystemClock.elapsedRealtime())
        } catch (failure: Throwable) {
            ui.captureRoute("ownerMutation-baseline-failure")
            throw failure
        }
    }

    private fun submitMutationAndStartReplacement(): UiDevice {
        val ui = launchFunctionalFixture("ownerMutation")
        try {
            ui.selectTab("Contacts")
            ui.waitForSettledContacts()
            checkNotNull(ui.findObject(By.desc("Add contact"))).click()
            val title = By.text("New contact")
            ui.requireVisible(title)
            val fields = ui.findObjects(By.clazz("android.widget.EditText")).sortedBy { it.visibleBounds.top }
            check(fields.size == 3) { "Expected first name, last name and phone in contact editor" }
            fields.first().setText("Local fixture name")
            fields.last().setText("15550000123")
            val confirm = By.text("Add")
            // UiObject2.setText uses an accessibility action, which can fill fields without opening
            // the keyboard. In that case Back closes the contact dialog instead of hiding the IME.
            val imeVisible = InstrumentationRegistry.getInstrumentation().uiAutomation.windows
                .any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
            if (imeVisible && !ui.hasObject(confirm)) ui.pressBack()
            ui.requireVisible(title)
            ui.requireVisible(confirm)
            ui.captureRoute("ownerMutation-before-submit")
            val add = checkNotNull(ui.findObject(confirm))
            check(add.isEnabled) { "The real Add button is not enabled after filling fixture data" }
            add.click()
            return ui
        } catch (failure: Throwable) {
            ui.captureRoute("ownerMutation-failure")
            throw failure
        }
    }

    private fun UiDevice.returnToReplacementContacts() {
        requireGone(page("Contacts"))
        requireGone(By.text(CONTACT))
        requireVisible(chatsReady())
        selectTab("Contacts")
    }

    private fun replacementContact() =
        page("Contacts").hasDescendant(By.text(Pattern.compile("Beta Fixture [0-9]{3}")))

    private fun UiDevice.assertReplacementContacts(case: String) {
        returnToReplacementContacts()
        requireVisible(replacementContact())
        requireGone(By.text(CONTACT))
        check(!hasObject(By.text("New contact"))) { "Previous session's contact editor reappeared" }
        // Clock starts after reauth has reached its real Chats route. Wait beyond the fake old response.
        SystemClock.sleep(4_000L)
        requireVisible(replacementContact())
        requireGone(By.text(CONTACT))
        check(!hasObject(By.text("New contact"))) { "Late mutation reopened the contact editor" }
        requireGone(contactProgress())
        captureRoute(case)
        Log.i(UI_TAG, "candidate=" + case + " outcome=pass atMs=" + SystemClock.elapsedRealtime())
    }

    @Test
    fun emptySnapshotSurvivesFailedSilentRevalidation() {
        val ui = launchFunctionalFixture("staleEmpty")
        val empty = page("Contacts").hasDescendant(By.text("No contacts yet"))
        ui.selectTab("Contacts")
        ui.requireVisible(empty)
        ui.selectTab("Settings")
        ui.requireVisible(settingsReady())
        ui.requireGone(page("Contacts"))
        ui.selectTab("Contacts")
        ui.requireVisible(empty)
        ui.requireGone(contactProgress())
        Log.i(UI_TAG, "candidate=emptyFresh outcome=pass atMs=" + SystemClock.elapsedRealtime())
        ui.selectTab("Settings")
        ui.requireVisible(settingsReady())
        ui.requireGone(page("Contacts"))
        SystemClock.sleep(31_000L)
        ui.selectTab("Contacts")
        ui.requireVisible(empty)
        // The fake failed request lasts 650ms; inspect the visible state before and after it.
        repeat(5) {
            check(!ui.hasObject(By.clazz("android.widget.ProgressBar")))
            check(ui.hasObject(empty))
            SystemClock.sleep(130L)
        }
        ui.requireGone(By.text("Retry"))
        ui.captureRoute("emptyStale")
        Log.i(UI_TAG, "candidate=emptyStale outcome=pass atMs=" + SystemClock.elapsedRealtime())
    }

    @Test
    fun coveringWithChatAndBackKeepsFreshContacts() {
        val ui = launchFunctionalFixture("overlayBack")
        ui.selectTab("Contacts")
        ui.waitForSettledContacts()
        checkNotNull(ui.findObject(By.text(CONTACT))).click()
        ui.requireVisible(By.text("Synthetic navigation chat"))
        ui.requireGone(contactContent())
        ui.pressBack()
        ui.waitForSettledContacts()
        ui.captureRoute("overlayBack")
        Log.i(UI_TAG, "candidate=overlayBack outcome=pass atMs=" + SystemClock.elapsedRealtime())
    }

    private fun MacrobenchmarkScope.launchAppFromChats() {
        killApp()
        startActivityAndWait { it.setClassName(target, FIXTURE) }
        device.requireVisible(chatsReady())
    }

    private fun launchFunctionalFixture(case: String, opensChats: Boolean = true): UiDevice {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("am force-stop " + target)
        val result = device.executeShellCommand(
            "am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
                "-f 0x10000000 -n " + target + "/" + FIXTURE + " --es fixture_case " + case
        )
        check(result.contains("Status: ok") && result.contains(FIXTURE)) {
            "Could not start the shell-only fixture: " + result
        }
        if (opensChats) device.requireVisible(chatsReady())
        return device
    }

    private fun UiDevice.selectTab(label: String) {
        val candidates = findObjects(By.text(label)).ifEmpty { findObjects(By.desc(label)) }
        checkNotNull(candidates.maxByOrNull { it.visibleBounds.bottom }) {
            "The production tab selector was absent: " + label
        }.click()
    }

    private fun UiDevice.sampleContacts(visit: String) {
        val start = SystemClock.elapsedRealtime()
        Log.i(UI_TAG, "sample=start visit=" + visit + " atMs=" + start)
        selectTab("Contacts")
        var firstPage = -1L
        var firstContent = -1L
        var lastProgressEnd = -1L
        val progressWindows = mutableListOf<String>()
        var progressOpenedAt: Long? = null
        var progressEntries = 0
        var progressDurationMs = 0L
        var progressSamples = 0
        var samples = 0
        var maxSampleGapMs = 0L
        var previousObservationAt = start
        var settledSample = false
        while (SystemClock.elapsedRealtime() - start < OBSERVATION_DEADLINE_MS) {
            // Look up the live page once per observation and only scan its descendants. During
            // AnimatedContent handoff a detached node is missing data, not evidence that progress ended.
            val pageVisible: Boolean
            val contentVisible: Boolean
            val progressVisible: Boolean
            try {
                val snapshot = findObject(page("Contacts"))
                pageVisible = snapshot != null
                contentVisible = snapshot?.hasObject(By.text(CONTACT)) == true
                progressVisible = snapshot?.hasObject(By.clazz("android.widget.ProgressBar")) == true
            } catch (_: StaleObjectException) {
                SystemClock.sleep(POLL_MS)
                continue
            }
            val now = SystemClock.elapsedRealtime()
            maxSampleGapMs = maxOf(maxSampleGapMs, now - previousObservationAt)
            previousObservationAt = now
            samples++
            if (pageVisible && firstPage < 0L) firstPage = now - start
            if (contentVisible && firstContent < 0L) firstContent = now - start
            if (progressVisible) {
                progressSamples++
                if (progressOpenedAt == null) {
                    progressOpenedAt = now
                    progressEntries++
                }
            } else if (progressOpenedAt != null) {
                progressDurationMs += now - progressOpenedAt
                progressWindows += progressOpenedAt.toString() + ":" + now
                lastProgressEnd = now - start
                progressOpenedAt = null
            }
            if (now - start >= OBSERVATION_MS && pageVisible && contentVisible &&
                !progressVisible && samples >= MIN_SAMPLES) {
                settledSample = true
                break
            }
            SystemClock.sleep(POLL_MS)
        }
        val settledContent = maxOf(firstContent, lastProgressEnd)
        if (!settledSample || progressOpenedAt != null || firstPage < 0L || firstContent < firstPage) {
            val diagnostic = "sample=invalid visit=" + visit + " pageMs=" + firstPage + " contentMs=" + firstContent +
                " progressEntries=" + progressEntries + " samples=" + samples + " maxSampleGapMs=" + maxSampleGapMs
            Log.e(UI_TAG, diagnostic)
            captureRoute("sample-failed-" + visit)
            error(diagnostic)
        }
        Log.i(
            UI_TAG,
            "sample=end visit=" + visit + " atMs=" + SystemClock.elapsedRealtime() +
                " pageMs=" + firstPage + " contentMs=" + firstContent + " settledContentMs=" + settledContent +
                " progressEntries=" + progressEntries + " progressMs=" + progressDurationMs +
                " progressSamples=" + progressSamples + " samples=" + samples + " maxSampleGapMs=" + maxSampleGapMs +
                " progressWindows=" + progressWindows.joinToString(",").ifEmpty { "-" },
        )
    }

    private fun UiDevice.waitForSettledContacts() {
        requireVisible(contactContent())
        requireGone(contactProgress())
    }

    private fun UiDevice.requireVisible(selector: BySelector) {
        check(wait(Until.hasObject(selector), LAUNCH_TIMEOUT_MS)) { "Missing real route content: " + selector }
    }

    private fun UiDevice.requireGone(selector: BySelector) {
        check(wait(Until.gone(selector), LAUNCH_TIMEOUT_MS)) { "Stale page/loading state: " + selector }
    }

    private fun page(tab: String) = By.res("MainTabPage-" + tab)
    private fun chatsReady() = page("Chats").hasDescendant(By.text("Synthetic navigation chat"))
    private fun settingsReady() = page("Settings").hasDescendant(By.text("Privacy and account"))
    private fun contactContent() = page("Contacts").hasDescendant(By.text(CONTACT))
    private fun contactProgress() = page("Contacts").hasDescendant(By.clazz("android.widget.ProgressBar"))

    private companion object {
        const val FIXTURE = "com.beykus.beygram.benchmarkfixture.ContactsTabBenchmarkActivity"
        const val UI_TAG = "BeyGramTabUi"
        val CONTACT: Pattern = Pattern.compile("Alpha Fixture [0-9]{3}")
        const val OBSERVATION_MS = 1_800L
        const val OBSERVATION_DEADLINE_MS = 5_000L
        const val POLL_MS = 25L
        const val MIN_SAMPLES = 5
        const val ITERATIONS = 10
        const val COLD_PROBE_ITERATIONS = 12
    }
}
