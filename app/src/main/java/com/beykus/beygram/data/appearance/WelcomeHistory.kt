package com.beykus.beygram.data.appearance

import android.content.Context
import android.content.SharedPreferences

/** Bump only for a new curated set of cards, NOT for every DEV APK or patch build. */
internal const val WelcomeEdition = 1

/**
 * One record per app install, never per Telegram identity. Before we had a marker, the package
 * timestamps distinguish an upgraded installation from a clean one. An unknown install defaults
 * to no announcement. Timestamps alone must never re-arm a dismissed edition.
 */
internal class WelcomeHistory(
    private val prefs: SharedPreferences,
    firstInstallTime: Long,
    lastUpdateTime: Long,
    private val edition: Int = WelcomeEdition
) {
    init {
        if (!prefs.contains(SEEN)) {
            val upgraded = firstInstallTime > 0L && lastUpdateTime > firstInstallTime
            prefs.edit()
                .putInt(SEEN, if (upgraded) 0 else edition)
                .putBoolean(FIRST, !upgraded)
                .apply()
        }
    }

    val needsIntroduction: Boolean get() = prefs.getBoolean(FIRST, false)
    val hasNews: Boolean get() = !needsIntroduction && prefs.getInt(SEEN, edition) < edition

    fun finishIntroduction() {
        if (!needsIntroduction) return
        prefs.edit().putBoolean(FIRST, false)
            .putInt(SEEN, maxOf(edition, prefs.getInt(SEEN, edition))).apply()
    }

    fun acknowledge() {
        if (hasNews) prefs.edit().putInt(SEEN, edition).apply()
    }

    companion object {
        private const val SEEN = "seen_edition"
        private const val FIRST = "first_start"

        fun open(context: Context): WelcomeHistory {
            val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
            return WelcomeHistory(
                context.getSharedPreferences("welcome_history", Context.MODE_PRIVATE),
                info?.firstInstallTime ?: 0L,
                info?.lastUpdateTime ?: 0L
            )
        }
    }
}
