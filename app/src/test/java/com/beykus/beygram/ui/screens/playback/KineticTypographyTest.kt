package com.beykus.beygram.ui.screens.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KineticTypographyTest {
    @Test
    fun theSameSeedAlwaysRestoresTheSameTypographyAndTransition() {
        for (seed in -20..20) {
            val first = kineticSceneStyle(seed, KineticSection.Verse)
            val second = kineticSceneStyle(seed, KineticSection.Verse)
            assertEquals(first, second)
            assertNotEquals(first.main.typeface to first.main.weight, first.accent.typeface to first.accent.weight)
        }
    }

    @Test
    fun theLibraryCoversDistinctFamiliesTransitionsAndOutlineStates() {
        val styles = (0..47).map { kineticSceneStyle(it * 17, KineticSection.Verse) }
        val families = styles.map { it.main.typeface }.toSet()
        assertTrue(families.containsAll(setOf(
            KineticTypeface.Sans,
            KineticTypeface.Serif,
            KineticTypeface.Mono,
            KineticTypeface.Display,
        )))
        assertTrue(styles.map { it.transition }.toSet().size >= 5)
        assertTrue(styles.any { it.outlineWords })
        assertTrue(styles.any { !it.outlineWords })
    }

    @Test
    fun adjacentPhrasesShareATypeBlockButNotTheSameTransition() {
        val styles = (400..403).map { kineticSceneStyle(it, KineticSection.Verse) }
        assertEquals(1, styles.map { it.main }.toSet().size)
        assertEquals(1, styles.map { it.outlineWords }.toSet().size)
        assertEquals(4, styles.map { it.transition }.toSet().size)
        assertNotEquals(styles[0].transition, styles[1].transition)
        assertNotEquals(styles[0].main, kineticSceneStyle(404, KineticSection.Verse).main)
    }

    @Test
    fun refrainAccentsUseTheirOwnPoolWithoutMatchingTheMainStyle() {
        for (seed in 0..30) {
            val style = kineticSceneStyle(seed, KineticSection.Refrain)
            assertNotEquals(style.main.typeface to style.main.weight, style.accent.typeface to style.accent.weight)
            assertTrue(style.transition in KineticTransition.entries)
        }
        assertFalse(KineticSceneStyle.Default.outlineWords)
    }
}