package com.pimentel.band9uploader.health

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/** One mark; [from]/[to] are fractions of the x axis, [low]/[high] are y values. */
data class Mark(val from: Float, val to: Float, val low: Float, val high: Float, val label: String)

enum class ChartStyle {
    BARS, LINE, DOTS,
    /** Bars whose width is their real length in time. */
    SPANS,
}

data class HealthChart(
    val title: String,
    val headline: String,
    val style: ChartStyle,
    val marks: List<Mark>,
    val yMin: Float,
    val yMax: Float,
    /** Grid line value to its label. */
    val yTicks: List<Pair<Float, String>>,
    /** Fraction of the x axis to its label. */
    val xTicks: List<Pair<Float, String>>,
    val emptyText: String = "No data",
)

/** Everything one chart page needs for one local day. */
data class DayData(
    val date: LocalDate,
    val fromSec: Long,
    val toSec: Long,
    val totals: SampleStore.DayAggregate?,
    val minutes: List<XiaomiActivitySample>,
    val heartRate: List<SampleStore.HrPoint>,
    val spo2: List<SampleStore.ValuePoint>,
    val stress: List<SampleStore.ValuePoint>,
    val night: SleepNightAssembler.Night?,
)

/** Turns stored samples into chart models. No Android classes, so it runs in unit tests. */
object HealthCharts {
    private const val NO_STRESS = "No stress readings. Measure with the Stress app on the band, then tap Sync now."
    private const val NO_SLEEP = "No sleep recorded. Wear the band overnight to see it here."
    private val LANES = listOf("Deep", "Light", "REM", "Awake")

    fun day(d: DayData, zone: ZoneId): List<HealthChart> {
        val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)
        fun time(sec: Long) = clock.format(Instant.ofEpochSecond(sec))
        val span = (d.toSec - d.fromSec).toFloat()
        fun x(sec: Long) = ((sec - d.fromSec) / span).coerceIn(0f, 1f)
        val hours = listOf(0, 6, 12, 18, 24).map { it / 24f to "%02d".format(Locale.ROOT, it) }
        fun point(sec: Long, value: Int, unit: String) =
            Mark(x(sec), x(sec), value.toFloat(), value.toFloat(), "${time(sec)} · $value$unit")

        val hourly = d.minutes.filter { it.steps != NOT_MEASURED && it.steps > 0 }
            .groupBy { (it.timestampSec - d.fromSec) / 3600 }.toSortedMap()
            .map { (hour, rows) ->
                val start = d.fromSec + hour * 3600
                val steps = rows.sumOf { it.steps }
                Mark(x(start), x(start + 3600), 0f, steps.toFloat(), "${time(start)}–${time(start + 3600)} · $steps steps")
            }
        val t = d.totals
        val stepsText = listOfNotNull(
            t?.steps?.let(::count),
            t?.distanceMeters?.let { "%.1f km".format(Locale.ROOT, it / 1000) },
            t?.activeCalories?.let { "${it.roundToInt()} kcal" },
        ).joinToString(" · ")

        return listOf(
            fromZero("Steps", stepsText, hourly, hours),
            padded("Heart rate", summary(d.heartRate.map { it.bpm }, " bpm"), ChartStyle.LINE,
                d.heartRate.map { point(it.timestampSec, it.bpm, " bpm") }, hours),
            spo2(summary(d.spo2.map { it.value }, "%"), ChartStyle.DOTS, d.spo2.map { point(it.timestampSec, it.value, "%") }, hours),
            stress(summary(d.stress.map { it.value }, ""), ChartStyle.LINE, d.stress.map { point(it.timestampSec, it.value, "") }, hours),
            sleepNight(d.night, ::time),
        )
    }

    fun week(days: List<DayData>): List<HealthChart> {
        val n = days.size.toFloat()
        val names = days.map { it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) }
        val xTicks = names.mapIndexed { i, name -> (i + 0.5f) / n to name }
        fun bar(i: Int, low: Float, high: Float, text: String) = Mark(i / n, (i + 1) / n, low, high, "${names[i]} · $text")
        fun ranges(unit: String, values: (DayData) -> List<Int>) = days.mapIndexedNotNull { i, d ->
            values(d).takeIf { it.isNotEmpty() }
                ?.let { bar(i, it.min().toFloat(), it.max().toFloat(), summary(it, unit)) }
        }
        fun <T : Number> average(values: List<T>, text: (Double) -> String) =
            if (values.isEmpty()) "" else "avg " + text(values.map { it.toDouble() }.average())

        val steps = days.map { it.totals?.steps }
        val sleep = days.map { it.totals?.sleepMinutes }
        val sleepBars = sleep.mapIndexedNotNull { i, m -> m?.let { bar(i, 0f, it / 60f, duration(it)) } }
        val sleepTop = maxOf(8f, ceil(sleepBars.maxOfOrNull { it.high } ?: 0f))
        val stress = days.map { d -> d.stress.map { it.value } }
        return listOf(
            fromZero("Steps", average(steps.filterNotNull()) { count(it.roundToInt()) + " a day" },
                steps.mapIndexedNotNull { i, s -> s?.let { bar(i, 0f, it.toFloat(), "${count(it)} steps") } }, xTicks),
            padded("Heart rate", summary(days.flatMap { d -> d.heartRate.map { it.bpm } }, " bpm"), ChartStyle.BARS,
                ranges(" bpm") { d -> d.heartRate.map { it.bpm } }, xTicks),
            spo2(summary(days.flatMap { d -> d.spo2.map { it.value } }, "%"), ChartStyle.BARS,
                ranges("%") { d -> d.spo2.map { it.value } }, xTicks),
            stress(summary(stress.flatten(), ""), ChartStyle.BARS, ranges("") { d -> d.stress.map { it.value } }, xTicks),
            HealthChart("Sleep", average(sleep.filterNotNull()) { duration(it.roundToInt()) }, ChartStyle.BARS, sleepBars,
                0f, sleepTop, listOf(0f, sleepTop / 2, sleepTop).map { it to "${label(it)} h" }, xTicks, NO_SLEEP),
        )
    }

    private fun sleepNight(night: SleepNightAssembler.Night?, time: (Long) -> String): HealthChart {
        val s = night?.main
        val spans = s?.displaySegments().orEmpty().filter { it.kind.isSleep }
        val start = s?.startSec ?: 0L
        val length = ((s?.endSec ?: 1L) - start).coerceAtLeast(1L).toFloat()
        val marks = spans.map {
            val lane = when (it.kind) {
                SleepNightAssembler.Kind.DEEP -> 0
                SleepNightAssembler.Kind.REM -> 2
                SleepNightAssembler.Kind.AWAKE -> 3
                else -> 1
            }
            val name = if (it.kind == SleepNightAssembler.Kind.ASLEEP_UNSTAGED) "Asleep" else LANES[lane]
            Mark((it.startSec - start) / length, (it.endSec - start) / length, lane + 0.15f, lane + 0.85f,
                "${time(it.startSec)}–${time(it.endSec)} · $name")
        }
        return HealthChart(
            "Sleep", night?.sessions?.sumOf { it.totalMinutes }?.let(::duration).orEmpty(), ChartStyle.SPANS, marks, 0f, 4f,
            LANES.mapIndexed { i, name -> i + 0.5f to name },
            if (s == null) emptyList() else listOf(0f to time(s.startSec), 1f to time(s.endSec)), NO_SLEEP,
        )
    }

    private fun fromZero(title: String, headline: String, marks: List<Mark>, xTicks: List<Pair<Float, String>>): HealthChart {
        val top = niceTop(marks.maxOfOrNull { it.high } ?: 0f)
        return HealthChart(title, headline, ChartStyle.BARS, marks, 0f, top,
            listOf(0f, top / 2, top).map { it to label(it) }, xTicks)
    }

    private fun padded(title: String, headline: String, style: ChartStyle, marks: List<Mark>, xTicks: List<Pair<Float, String>>): HealthChart {
        val lo = ((marks.minOfOrNull { it.low } ?: 40f) / 20).toInt() * 20f
        val hi = maxOf(lo + 40f, ceil((marks.maxOfOrNull { it.high } ?: 100f) / 20) * 20f)
        return HealthChart(title, headline, style, marks, lo, hi, listOf(lo, (lo + hi) / 2, hi).map { it to label(it) }, xTicks)
    }

    private fun spo2(headline: String, style: ChartStyle, marks: List<Mark>, xTicks: List<Pair<Float, String>>): HealthChart {
        val lo = minOf(90f, ((marks.minOfOrNull { it.low } ?: 90f) / 10).toInt() * 10f)
        return HealthChart("Blood oxygen (SpO₂)", headline, style, marks, lo, 100f,
            listOf(lo, (lo + 100f) / 2, 100f).map { it to "${label(it)}%" }, xTicks)
    }

    private fun stress(headline: String, style: ChartStyle, marks: List<Mark>, xTicks: List<Pair<Float, String>>) =
        HealthChart("Stress", headline, style, marks, 0f, 100f, listOf(0f, 50f, 100f).map { it to label(it) }, xTicks, NO_STRESS)

    private fun summary(values: List<Int>, unit: String): String = when {
        values.isEmpty() -> ""
        values.min() == values.max() -> "${values.min()}$unit"
        else -> "${values.min()}–${values.max()}$unit · avg ${values.average().roundToInt()}"
    }

    private fun duration(minutes: Int) = "${minutes / 60} h ${minutes % 60} min"
    private fun count(n: Int) = "%,d".format(Locale.ROOT, n)
    private fun label(v: Float) = if (v % 1f == 0f) count(v.toInt()) else v.toString()

    /** Smallest 1/2/5 × 10ⁿ at or above [max], and at least 10. */
    fun niceTop(max: Float): Float {
        var step = 10f
        while (true) {
            for (m in listOf(1f, 2f, 5f)) if (step * m >= max) return step * m
            step *= 10
        }
    }
}
