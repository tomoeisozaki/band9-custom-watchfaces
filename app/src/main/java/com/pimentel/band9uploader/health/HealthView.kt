package com.pimentel.band9uploader.health

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.pimentel.band9uploader.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

/** The Health tab: day or week charts from the stored band history. */
class HealthView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    private val worker = Executors.newSingleThreadExecutor()
    private var end: LocalDate = LocalDate.now()
    private var weekly = false
    private var request = 0

    private val label: TextView
    private val next: MaterialButton
    private val status: TextView
    private val charts: LinearLayout
    val syncButton: MaterialButton
    val healthConnectSwitch: MaterialSwitch
    val workoutGpsSwitch: MaterialSwitch
    private val workouts: LinearLayout

    /** Called with a file name and GPX text. */
    var onSaveRoute: (String, String) -> Unit = { _, _ -> }

    init {
        orientation = VERTICAL
        SampleStore.init(context)
        LayoutInflater.from(context).inflate(R.layout.view_health, this, true)
        label = findViewById(R.id.tvHealthRange)
        next = findViewById(R.id.btnHealthNext)
        status = findViewById(R.id.tvHealthSync)
        charts = findViewById(R.id.containerHealthCharts)
        healthConnectSwitch = findViewById(R.id.swHealthConnect)
        workoutGpsSwitch = findViewById(R.id.swWorkoutGps)
        workouts = findViewById(R.id.containerWorkouts)
        syncButton = findViewById(R.id.btnHealthSync)
        next.setOnClickListener { move(1) }
        findViewById<MaterialButton>(R.id.btnHealthPrev).setOnClickListener { move(-1) }
        findViewById<MaterialButtonToggleGroup>(R.id.groupHealthRange).addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                weekly = id == R.id.btnHealthWeek
                reload()
            }
        }
    }

    fun setSyncStatus(text: String?) {
        status.text = text ?: "Syncs when the band connects, then every hour."
    }

    fun setHealthConnectStatus(text: String?) {
        if (text != null) findViewById<TextView>(R.id.tvHealthConnect).text = text
    }

    private fun move(direction: Long) {
        end = minOf(end.plusDays(direction * if (weekly) 7 else 1), LocalDate.now())
        reload()
    }

    fun reload() {
        val today = LocalDate.now()
        val days = if (weekly) (6L downTo 0L).map { end.minusDays(it) } else listOf(end)
        label.text = when {
            weekly -> "${DATE.format(days.first())} – ${DATE.format(end)}"
            end == today -> "Today"
            else -> DAY.format(end)
        }
        next.isEnabled = end < today
        val id = ++request
        val week = weekly
        worker.execute {
            val data = days.map(::load)
            val models = if (week) HealthCharts.week(data) else HealthCharts.day(data.single(), ZoneId.systemDefault())
            val recent = SampleStore.recentWorkouts(20)
            post {
                if (id == request) {
                    show(models)
                    showWorkouts(recent)
                }
            }
        }
    }

    private fun load(date: LocalDate): DayData {
        val (from, to) = SampleStore.dayRange(date)
        return DayData(
            date, from, to, SampleStore.dayAggregate(date), SampleStore.loadActivity(from, to),
            SampleStore.heartRate(from, to), SampleStore.spo2(from, to), SampleStore.stress(from, to), SampleStore.sleepNight(date),
        )
    }

    private fun show(models: List<HealthChart>) {
        charts.removeAllViews()
        for (model in models) {
            val card = LayoutInflater.from(context).inflate(R.layout.item_health_chart, charts, false)
            card.findViewById<TextView>(R.id.tvChartTitle).text = model.title
            val headline = card.findViewById<TextView>(R.id.tvChartHeadline)
            val body = card.findViewById<LinearLayout>(R.id.containerChart)
            if (model.marks.isEmpty()) {
                headline.text = model.headline.ifEmpty { model.emptyText }
                if (model.headline.isEmpty()) headline.setTextColor(context.getColor(R.color.text_secondary))
            } else {
                headline.text = model.headline
                body.addView(HealthChartView(context, model) { headline.text = it ?: model.headline })
            }
            charts.addView(card)
        }
    }

    private fun showWorkouts(recent: List<SampleStore.StoredWorkout>) {
        workouts.removeAllViews()
        if (recent.isEmpty()) {
            workouts.addView(TextView(context).apply {
                text = "No workouts recorded on the band yet."
                setTextColor(context.getColor(R.color.text_secondary))
            })
        }
        for (w in recent) {
            val name = Workouts.name(w.workoutType)
            val start = Instant.ofEpochSecond(w.startSec).atZone(ZoneId.systemDefault())
            val row = LayoutInflater.from(context).inflate(R.layout.item_alarm_row, workouts, false)
            row.findViewById<TextView>(R.id.tvAlarmTime).text = "$name · ${WORKOUT.format(start)}"
            row.findViewById<TextView>(R.id.tvAlarmSubtitle).apply {
                text = Workouts.details(w)
                maxLines = 2
            }
            row.findViewById<View>(R.id.swAlarmEnabled).visibility = View.GONE
            row.findViewById<MaterialButton>(R.id.btnAlarmDelete).apply {
                text = "Route"
                visibility = if (w.hasGps) View.VISIBLE else View.GONE
                setOnClickListener { showRoute(name, start, w.startSec) }
            }
            workouts.addView(row)
        }
    }

    private fun showRoute(name: String, start: ZonedDateTime, startSec: Long) {
        val track = SampleStore.workoutTrack(startSec)
        MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_Band9_Dialog)
            .setTitle(name)
            .setView(RouteView(context, track))
            .setPositiveButton("Save GPX") { _, _ -> onSaveRoute("workout-${FILE.format(start)}.gpx", Workouts.gpx(name, track)) }
            .setNegativeButton("Close", null)
            .show()
    }

    private companion object {
        val WORKOUT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.ENGLISH)
        val FILE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT)
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
    }
}
