package com.beykus.beygram.macrobenchmark

import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The account-free fixture exercises production chat rows and text bubbles, not signed-in startup. */
@LargeTest
@RunWith(AndroidJUnit4::class)
class SyntheticUiBaselineBenchmark {
    @get:Rule val benchmark = MacrobenchmarkRule()

    private val target = Benchmarks.targetPackage().also {
        require(it == "com.beykus.beygram.dev.benchmark") { "Use only the disposable devBenchmark fixture." }
    }

    @Test
    fun coldFixtureDisplay() = benchmark.measureRepeated(
        packageName = target,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.None(),
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
    ) {
        startFixture()
    }

    @Test
    fun scrollChatList() = benchmark.measureRepeated(
        packageName = target,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.None(),
        iterations = ITERATIONS,
        setupBlock = { startFixture() },
    ) {
        scrollAndProveMovement(LIST, FIRST_CHAT)
    }

    @Test
    fun openChatAndReturn() = benchmark.measureRepeated(
        packageName = target,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.None(),
        iterations = ITERATIONS,
        setupBlock = { startFixture() },
    ) {
        openChat()
        device.pressBack()
        requireItem(FIRST_CHAT)
        check(!device.hasObject(By.res(HISTORY))) { "Back did not restore the synthetic chat list." }
    }

    @Test
    fun scrollTextHistory() = benchmark.measureRepeated(
        packageName = target,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.None(),
        iterations = ITERATIONS,
        setupBlock = { startFixture(); openChat() },
    ) {
        scrollAndProveMovement(HISTORY, FIRST_MESSAGE)
    }

    private fun MacrobenchmarkScope.startFixture() {
        startActivityAndWait { it.setClassName(target, FIXTURE) }
        requireItem(FIRST_CHAT)
        check(device.hasObject(By.res(LIST)) && !device.hasObject(By.res(HISTORY))) {
            "The isolated fixture did not start at the chat list."
        }
    }

    private fun MacrobenchmarkScope.openChat() {
        val row = checkNotNull(device.findObject(By.res(FIRST_CHAT)))
        row.click()
        requireItem(FIRST_MESSAGE)
        check(device.hasObject(By.res(HISTORY))) { "The synthetic conversation did not open." }
    }

    private fun MacrobenchmarkScope.requireItem(tag: String) {
        check(device.wait(Until.hasObject(By.res(tag)), LAUNCH_TIMEOUT_MS)) {
            "Synthetic benchmark did not expose " + tag
        }
    }

    private fun MacrobenchmarkScope.scrollAndProveMovement(container: String, first: String) {
        val firstItem = By.res(first)
        requireItem(first)
        repeat(SCROLLS) {
            val list = checkNotNull(device.findObject(By.res(container)))
            list.setGestureMargin(device.displayWidth / 5)
            list.scroll(Direction.DOWN, SCROLL_DISTANCE)
        }
        device.waitForIdle()
        check(!device.hasObject(firstItem) && device.hasObject(By.res(container))) {
            "The fixture list did not actually scroll: " + container
        }
    }

    private companion object {
        const val FIXTURE = "com.beykus.beygram.benchmarkfixture.ChatProfileFixtureActivity"
        const val LIST = "bg_profile_chat_list"
        const val HISTORY = "bg_profile_history"
        const val FIRST_CHAT = "bg_profile_chat_1"
        const val FIRST_MESSAGE = "bg_profile_message_1"
        const val ITERATIONS = 10
        const val SCROLLS = 2
        const val SCROLL_DISTANCE = 0.85f
    }
}
