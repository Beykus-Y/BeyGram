package com.beykus.beygram.domain.model

import java.util.Locale

/** Minutes from Monday, using the published business time zone, not the viewer's time zone. */
data class ProfileBusinessInterval(val startMinute: Int, val endMinute: Int)
data class ProfileBusinessHours(val timeZoneId: String, val intervals: List<ProfileBusinessInterval>)

private const val DAY_MINUTES = 1440
private const val WEEK_MINUTES = 7 * DAY_MINUTES

/** Seven Monday-first lists of day-local intervals. Split overnight and Sunday-to-Monday
 * intervals, coalesce overlaps, and fail closed on malformed server data. */
internal fun ProfileBusinessHours.dailyIntervals(): List<List<ProfileBusinessInterval>>? {
    if (timeZoneId.isBlank() || intervals.isEmpty()) return null
    if (intervals.any { it.startMinute !in 0 until WEEK_MINUTES ||
            it.endMinute <= it.startMinute || it.endMinute > WEEK_MINUTES + DAY_MINUTES ||
            it.endMinute - it.startMinute > WEEK_MINUTES }) return null
    val days = List(7) { mutableListOf<ProfileBusinessInterval>() }
    for (interval in intervals) {
        var start = interval.startMinute
        while (start < interval.endMinute) {
            val end = minOf(interval.endMinute, (start / DAY_MINUTES + 1) * DAY_MINUTES)
            val dayStart = start / DAY_MINUTES * DAY_MINUTES
            days[(start / DAY_MINUTES) % 7].add(ProfileBusinessInterval(start - dayStart, end - dayStart))
            start = end
        }
    }
    return days.map { day ->
        val merged = mutableListOf<ProfileBusinessInterval>()
        for (interval in day.sortedBy { it.startMinute }) {
            val previous = merged.lastOrNull()
            if (previous != null && previous.endMinute >= interval.startMinute) {
                merged[merged.lastIndex] = previous.copy(endMinute = maxOf(previous.endMinute, interval.endMinute))
            } else merged.add(interval)
        }
        merged.toList()
    }
}

internal data class ProfilePublicUsername(val name: String, val collectible: Boolean)

/** TDLib's active order determines primary username. Never expose disabled/editable-only names. */
internal fun ProfileInfo.publicUsernames(): List<ProfilePublicUsername> {
    val collectible = collectibleUsernames.map { it.lowercase(Locale.ROOT) }.toSet()
    return usernames.filter { it.isNotBlank() }
        .distinctBy { it.lowercase(Locale.ROOT) }
        .map { ProfilePublicUsername(it, it.lowercase(Locale.ROOT) in collectible) }
}
