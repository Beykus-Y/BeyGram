package com.beykus.beygram.domain.model

import org.junit.Assert.*
import org.junit.Test

class ProfileDetailsTest {
    @Test fun splitsOvernightAndSundayWrap() {
        val hours = ProfileBusinessHours("Europe/Berlin", listOf(
            ProfileBusinessInterval(22 * 60, 26 * 60),
            ProfileBusinessInterval(6 * 1440 + 23 * 60, 7 * 1440 + 60)
        ))
        val days = requireNotNull(hours.dailyIntervals())
        assertEquals(listOf(ProfileBusinessInterval(0, 60), ProfileBusinessInterval(1320, 1440)), days[0])
        assertEquals(listOf(ProfileBusinessInterval(0, 120)), days[1])
        assertEquals(listOf(ProfileBusinessInterval(1380, 1440)), days[6])
        assertTrue(days[2].isEmpty())
    }

    @Test fun mergesOverlapAndFullWeek() {
        val hours = ProfileBusinessHours("UTC", listOf(ProfileBusinessInterval(0, 10080),
            ProfileBusinessInterval(60, 120)))
        assertEquals(List(7) { listOf(ProfileBusinessInterval(0, 1440)) }, hours.dailyIntervals())
    }

    @Test fun rejectsMalformedOrMissingSchedule() {
        assertNull(ProfileBusinessHours("UTC", listOf(ProfileBusinessInterval(100, 50))).dailyIntervals())
        assertNull(ProfileBusinessHours("UTC", listOf(ProfileBusinessInterval(0, 11521))).dailyIntervals())
        assertNull(ProfileBusinessHours("", listOf(ProfileBusinessInterval(0, 60))).dailyIntervals())
        assertNull(ProfileBusinessHours("UTC", emptyList()).dailyIntervals())
    }

    @Test fun keepsActiveOrderAndExplicitCollectibleFlag() {
        val info = ProfileInfo(1, "Example", username = "disabled",
            usernames = listOf("First", "Second", "first", "", "third"),
            collectibleUsernames = listOf("SECOND", "disabled"))
        assertEquals(listOf(ProfilePublicUsername("First", false), ProfilePublicUsername("Second", true),
            ProfilePublicUsername("third", false)), info.publicUsernames())
        assertTrue(info.copy(usernames = emptyList()).publicUsernames().isEmpty())
    }
}
