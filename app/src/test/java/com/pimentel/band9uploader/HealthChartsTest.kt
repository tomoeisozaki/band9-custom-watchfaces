package com.pimentel.band9uploader

import com.pimentel.band9uploader.health.DayData
import com.pimentel.band9uploader.health.HealthCharts
import com.pimentel.band9uploader.health.SampleStore
import com.pimentel.band9uploader.health.XiaomiActivitySample
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthChartsTest {
    private val zone = ZoneId.of("Asia/Makassar")
    private val date = LocalDate.of(2026, 12, 27)
    private val from = date.atStartOfDay(zone).toEpochSecond()

    private fun day(hr: List<Int> = emptyList(), minutes: List<XiaomiActivitySample> = emptyList()) = DayData(
        date, from, from + 86_400, null, minutes,
        hr.mapIndexed { i, v -> SampleStore.HrPoint(from + i * 60L, v, false) }, emptyList(), emptyList(), null,
    )

    @Test
    fun stepsAreGroupedByLocalHour() {
        val steps = HealthCharts.day(
            day(minutes = listOf(
                XiaomiActivitySample(timestampSec = from + 7 * 3600, steps = 30),
                XiaomiActivitySample(timestampSec = from + 7 * 3600 + 3540, steps = 12),
                XiaomiActivitySample(timestampSec = from + 8 * 3600, steps = 5),
                XiaomiActivitySample(timestampSec = from + 9 * 3600),
            )), zone,
        )[0]
        assertEquals(listOf("07:00–08:00 · 42 steps", "08:00–09:00 · 5 steps"), steps.marks.map { it.label })
        assertEquals(7 / 24f, steps.marks[0].from, 0.0001f)
        assertEquals(50f, steps.yMax, 0f)
    }

    @Test
    fun everyValueFitsInsideTheAxis() {
        val charts = HealthCharts.day(day(hr = listOf(46, 111, 180)), zone) + HealthCharts.week(listOf(day(hr = listOf(46, 111, 180))))
        for (c in charts) for (m in c.marks) assertTrue(c.title, m.low >= c.yMin && m.high <= c.yMax)
        assertEquals("46–180 bpm · avg 112", charts[1].headline)
    }

    @Test
    fun emptyDayHasNoMarksAndNoInventedZeros() {
        for (c in HealthCharts.day(day(), zone) + HealthCharts.week(List(7) { day() })) {
            assertTrue(c.title, c.marks.isEmpty())
            assertEquals(c.title, "", c.headline)
        }
    }
}
