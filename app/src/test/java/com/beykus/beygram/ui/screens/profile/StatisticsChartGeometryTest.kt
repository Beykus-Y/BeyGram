package com.beykus.beygram.ui.screens.profile

import android.app.Application
import com.beykus.beygram.domain.model.ChannelChartId
import com.beykus.beygram.domain.model.ChannelChartKind
import com.beykus.beygram.domain.model.ChannelChartPoint
import com.beykus.beygram.domain.model.ChannelChartSeries
import com.beykus.beygram.domain.model.ChannelStatisticsChart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class)
class StatisticsChartGeometryTest {
    @Test
    fun repeatedDrawsAtTheSameSizeReuseThePreparedPaths() {
        val chart = chart(ChannelChartKind.Line, series(1L, 3L, 2L))
        val cache = StatisticsChartGeometryCache()
        val key = key(chart)
        var builds = 0

        val first = cache.get(key) {
            builds++
            build(key)
        }
        repeat(30) {
            assertSame(first, cache.get(key) {
                builds++
                build(key)
            })
        }

        assertEquals(1, builds)
        assertTrue(first.layers.single() is ChartLayer.Line)
    }

    @Test
    fun changingDataModeSizeOrDensityInvalidatesTheGeometry() {
        val line = chart(ChannelChartKind.Line, series(1L, 3L, 2L))
        val cache = StatisticsChartGeometryCache()
        val initial = key(line)
        var builds = 0
        fun resolve(next: StatisticsChartGeometryKey) = cache.get(next) {
            builds++
            build(next)
        }

        resolve(initial)
        resolve(initial)
        assertEquals(1, builds)

        resolve(initial.copy(width = initial.width + 1f))
        assertEquals(2, builds)

        resolve(initial.copy(density = initial.density + 0.5f))
        assertEquals(3, builds)

        resolve(key(chart(ChannelChartKind.Step, series(1L, 3L, 2L))))
        assertEquals(4, builds)

        resolve(key(chart(ChannelChartKind.Line, series(1L, 4L, 2L))))
        assertEquals(5, builds)
    }

    @Test
    fun lineStepAreaAndBarKeepTheirDrawingPrimitives() {
        val line = build(key(chart(ChannelChartKind.Line, series(1L, 3L, 2L))))
        assertEquals(1, line.layers.size)
        assertTrue(line.layers.single() is ChartLayer.Line)
        assertTrue((line.layers.single() as ChartLayer.Line).path.getBounds().width > 0f)

        val step = build(key(chart(ChannelChartKind.Step, series(1L, 3L, 2L))))
        assertEquals(1, step.layers.size)
        assertTrue(step.layers.single() is ChartLayer.Line)
        assertTrue((step.layers.single() as ChartLayer.Line).path.getBounds().width > 0f)

        val area = build(
            key(
                chart(
                    ChannelChartKind.Area,
                    series(1L, 3L, 2L),
                    series(2L, 1L, 4L)
                )
            )
        )
        assertEquals(4, area.layers.size)
        assertTrue(area.layers[0] is ChartLayer.Fill)
        assertTrue(area.layers[1] is ChartLayer.Line)
        assertTrue(area.layers[2] is ChartLayer.Fill)
        assertTrue(area.layers[3] is ChartLayer.Line)

        val bars = build(
            key(
                chart(
                    ChannelChartKind.Bar,
                    series(1L, 3L, 2L),
                    series(2L, 1L, 4L)
                )
            )
        )
        assertEquals(6, bars.layers.size)
        assertTrue(bars.layers.all { it is ChartLayer.Bar })
    }

    @Test
    fun densityScalesThePreparedGeometry() {
        val chart = chart(ChannelChartKind.Line, series(1L, 3L, 2L))
        val normal = build(key(chart, density = 1f))
        val dense = build(key(chart, density = 2f))

        val normalBounds = (normal.layers.single() as ChartLayer.Line).path.getBounds()
        val denseBounds = (dense.layers.single() as ChartLayer.Line).path.getBounds()

        assertEquals(2f, normalBounds.left, 0.001f)
        assertEquals(4f, denseBounds.left, 0.001f)
        assertTrue(denseBounds.right < normalBounds.right)
    }

    @Test
    fun emptySeriesPrepareNothing() {
        val empty = build(
            key(
                chart(ChannelChartKind.Area, ChannelChartSeries("Empty", emptyList()))
            )
        )

        assertTrue(empty.layers.isEmpty())
    }

    private fun key(
        chart: ChannelStatisticsChart,
        series: List<ChannelChartSeries> = chart.series,
        width: Float = 320f,
        height: Float = 150f,
        density: Float = 2f
    ): StatisticsChartGeometryKey {
        val values = series.flatMap { it.points }.map { it.value }
        return StatisticsChartGeometryKey(
            chart = chart,
            series = series,
            width = width,
            height = height,
            density = density,
            minValue = values.minOrNull() ?: 0L,
            maxValue = values.maxOrNull() ?: 1L
        )
    }

    private fun build(key: StatisticsChartGeometryKey): StatisticsChartGeometry =
        buildStatisticsChartGeometry(
            key.chart,
            key.series,
            key.width,
            key.height,
            key.density,
            key.minValue,
            key.maxValue
        )

    private fun chart(
        kind: ChannelChartKind,
        vararg series: ChannelChartSeries
    ) = ChannelStatisticsChart(
        id = ChannelChartId.Members,
        kind = kind,
        series = series.toList()
    )

    private fun series(vararg values: Long): ChannelChartSeries = ChannelChartSeries(
        name = "Members",
        points = values.mapIndexed { index, value ->
            ChannelChartPoint(x = 1_000L + index * 1_000L, value = value)
        }
    )
}
