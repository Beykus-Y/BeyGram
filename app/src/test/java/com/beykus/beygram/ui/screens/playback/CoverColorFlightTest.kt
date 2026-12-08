package com.beykus.beygram.ui.screens.playback

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Cover colours share only the calculation for one already compatible key; no art or Bitmap enters the flight. */
@OptIn(ExperimentalCoroutinesApi::class)
class CoverColorFlightTest {
    @Test
    fun oneKeyIsCalculatedOnceForBothWaitingSurfaces() = runTest {
        val flights = CoverColorFlights(backgroundScope)
        val color = Color(0xFF336699)
        val gate = CompletableDeferred<Color?>()
        var calculations = 0
        val first = async { flights.await("cover:7:100") { calculations++; gate.await() } }
        val second = async { flights.await("cover:7:100") { calculations++; gate.await() } }
        runCurrent()
        assertEquals(1, calculations)
        gate.complete(color)
        assertEquals(color, first.await())
        assertEquals(color, second.await())
        assertEquals(1, calculations)
    }

    @Test
    fun differentCoverVersionsUseSeparateCalculations() = runTest {
        val flights = CoverColorFlights(backgroundScope)
        val gate = CompletableDeferred<Unit>()
        var calculations = 0
        val keys = listOf("cover:7:100", "cover:7:101", "cover:8:100")
        val colors = listOf(Color(0xFF336699), Color(0xFF33669A), Color(0xFF33669B))
        val readers = keys.mapIndexed { index, key ->
            async { flights.await(key) { calculations++; gate.await(); colors[index] } }
        }
        runCurrent()
        assertEquals(keys.size, calculations)
        gate.complete(Unit)
        assertEquals(colors, readers.map { it.await() })
        assertEquals(keys.size, calculations)
    }

    @Test
    fun cancellingOneSurfaceDoesNotCancelTheOtherSurface() = runTest {
        val flights = CoverColorFlights(backgroundScope)
        val color = Color(0xFF336699)
        val gate = CompletableDeferred<Color?>()
        var calculations = 0
        val first = async { flights.await("cover:7:100") { calculations++; gate.await() } }
        val second = async { flights.await("cover:7:100") { calculations++; gate.await() } }
        runCurrent()
        assertEquals(1, calculations)
        first.cancelAndJoin()
        gate.complete(color)
        assertEquals(color, second.await())
        assertEquals(1, calculations)
    }

    @Test
    fun cancellingTheLastSurfaceLetsTheNextOneCalculateAgain() = runTest {
        val flights = CoverColorFlights(backgroundScope)
        val abandonedGate = CompletableDeferred<Color?>()
        var calculations = 0
        val abandoned = async { flights.await("cover:7:100") { calculations++; abandonedGate.await() } }
        runCurrent()
        assertEquals(1, calculations)
        abandoned.cancelAndJoin()

        val color = Color(0xFF336699)
        val next = async { flights.await("cover:7:100") { calculations++; color } }
        assertEquals(color, next.await())
        assertEquals(2, calculations)
    }
}
