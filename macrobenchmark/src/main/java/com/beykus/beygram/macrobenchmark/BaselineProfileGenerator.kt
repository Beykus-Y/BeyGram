package com.beykus.beygram.macrobenchmark

import android.util.Log
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Collects genuine ART rules, not timings. See docs/macrobenchmark.md for the isolated package requirements. */
@LargeTest
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    private val packageName = Benchmarks.targetPackage()

    /** Existing signed-in route. Login, empty list or a static scroll are not valid results. */
    @Test
    fun generateBaselineProfile() = baselineProfileRule.collect(
        packageName = packageName,
        maxIterations = 12,
        stableIterations = 3,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        check(device.wait(Until.hasObject(By.res("benchmark_startup_chat_list")), LAUNCH_TIMEOUT_MS)) {
            Benchmarks.NO_ACCOUNT_MESSAGE
        }
        val list = checkNotNull(Benchmarks.chatList(device)) { Benchmarks.NO_ACCOUNT_MESSAGE }
        fun firstRowLabel(): String? = Benchmarks.firstChatRow(device)?.let {
            it.text?.toString()?.takeIf { label -> label.isNotBlank() }
                ?: it.contentDescription?.toString()?.takeIf { label -> label.isNotBlank() }
        }
        val before = firstRowLabel()
        list.setGestureMargin(device.displayWidth / 5)
        repeat(2) { list.scroll(Direction.DOWN, 0.8f) }
        device.waitForIdle()
        val after = firstRowLabel()
        check(before != null && after != null && after != before) { "The signed-in chat list did not move." }
        repeat(2) { list.scroll(Direction.UP, 0.8f) }
        check(openFirstChat() && device.wait(Until.hasObject(By.clazz("android.widget.EditText")), OPEN_CHAT_TIMEOUT_MS)) {
            "The chat composer did not appear; use a writable test conversation with history."
        }
        repeat(2) { Benchmarks.swipeVertically(device, up = false) }
        repeat(2) { Benchmarks.swipeVertically(device, up = true) }
        goBackFromChat()
        check(device.wait(Until.hasObject(By.res("benchmark_startup_chat_list")), LAUNCH_TIMEOUT_MS))
    }

    /** Account-free component journey, not a signed-in cold start or an input to DEX startup layout. */
    @Test
    fun generateSyntheticChatProfile() {
        require(packageName == "com.beykus.beygram.dev.benchmark") { "Only the isolated devBenchmark fixture is supported." }
        baselineProfileRule.collect(
            packageName = packageName,
            maxIterations = 12,
            stableIterations = 3,
            outputFilePrefix = "synthetic-chat",
            includeInStartupProfile = false,
            filterPredicate = { rule -> "Lcom/beykus/beygram/benchmarkfixture/" !in rule },
        ) {
            pressHome()
            startActivityAndWait { it.setClassName(packageName, "com.beykus.beygram.benchmarkfixture.ChatProfileFixtureActivity") }
            requireFixtureItem("bg_profile_chat_1")
            scrollUntilFirstHidden("bg_profile_chat_list", "bg_profile_chat_1")
            val first = By.res("bg_profile_chat_1")
            repeat(4) {
                if (!device.hasObject(first)) {
                    checkNotNull(device.findObject(By.res("bg_profile_chat_list"))).scroll(Direction.UP, 0.85f)
                    device.waitForIdle()
                }
            }
            requireFixtureItem("bg_profile_chat_1")
            checkNotNull(device.findObject(first)).click()
            requireFixtureItem("bg_profile_message_1")
            scrollUntilFirstHidden("bg_profile_history", "bg_profile_message_1")
            device.pressBack()
            requireFixtureItem("bg_profile_chat_1")
            Log.i("BeyGramProfile", "Synthetic route verified: list scroll, open, history scroll, back.")
        }
    }

    private fun MacrobenchmarkScope.requireFixtureItem(tag: String) {
        check(device.wait(Until.hasObject(By.res(tag)), LAUNCH_TIMEOUT_MS)) { "Fixture never exposed $tag." }
    }

    private fun MacrobenchmarkScope.scrollUntilFirstHidden(listTag: String, firstTag: String) {
        val first = By.res(firstTag)
        requireFixtureItem(firstTag)
        repeat(4) {
            if (device.hasObject(first)) {
                val list = checkNotNull(device.findObject(By.res(listTag))) { "Fixture list $listTag not found." }
                list.setGestureMargin(device.displayWidth / 5)
                list.scroll(Direction.DOWN, 0.85f)
                device.waitForIdle()
            }
        }
        check(!device.hasObject(first) && device.hasObject(By.res(listTag))) { "Fixture $listTag did not scroll." }
    }
}
