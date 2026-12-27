/*  Copyright (C) 2023-2024 José Rebelo            (Gadgetbridge XiaomiWorkoutType)
 *  Copyright (C) 2026 kidneyweakx                  (Kotlin port)
 *  Modified 2026 for Band 9 Companion EN: plain English names, GPX export and route view.
 *  AGPL-3.0-or-later. See LICENSE-AGPL-3.0.
 */
package com.pimentel.band9uploader.health

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import com.pimentel.band9uploader.R
import java.time.Instant
import java.util.Locale
import kotlin.math.cos

object Workouts {
    private val NAMES = mapOf(
        1 to "Outdoor running", 2 to "Walking", 3 to "Hiking", 4 to "Trekking", 5 to "Trail run",
        6 to "Outdoor cycling", 7 to "Indoor cycling", 8 to "Free training", 9 to "Pool swimming",
        10 to "Open water swimming", 11 to "Elliptical", 12 to "Yoga", 13 to "Rowing machine", 14 to "Jump rope",
        15 to "Outdoor walking", 16 to "HIIT", 17 to "Triathlon", 300 to "Stair climber", 303 to "Core training",
        304 to "Flexibility", 305 to "Pilates", 307 to "Stretching", 308 to "Strength training",
        311 to "Physical training", 499 to "Dance", 500 to "Boxing", 502 to "Martial arts", 600 to "Soccer",
        601 to "Basketball", 607 to "Table tennis", 608 to "Badminton", 609 to "Tennis", 619 to "Golf",
        700 to "Ice skating", 704 to "Ice hockey", 708 to "Snowboarding", 709 to "Skiing",
    )

    fun name(type: Int?): String = NAMES[type] ?: "Workout"

    fun details(w: SampleStore.StoredWorkout): String = listOfNotNull(
        w.activeSeconds?.let { "%d:%02d:%02d".format(Locale.ROOT, it / 3600, it / 60 % 60, it % 60) },
        w.distanceMeters?.takeIf { it > 0 }?.let { "%.2f km".format(Locale.ROOT, it / 1000.0) },
        (w.kcalTotal ?: w.kcal)?.let { "$it kcal" },
        w.hrAvg?.takeIf { it > 0 }?.let { "avg $it bpm" },
        w.steps?.takeIf { it > 0 }?.let { "$it steps" },
    ).joinToString(" · ")

    fun gpx(name: String, track: List<WorkoutGpsPoint>): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<gpx version=\"1.1\" creator=\"Band 9 Companion EN\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        append("<trk><name>").append(name).append("</name><trkseg>\n")
        for (p in track) {
            append("<trkpt lat=\"").append(p.latitude).append("\" lon=\"").append(p.longitude).append("\">")
            p.altitudeMeters?.let { append("<ele>").append(it).append("</ele>") }
            append("<time>").append(Instant.ofEpochSecond(p.timestampSec)).append("</time></trkpt>\n")
        }
        append("</trkseg></trk></gpx>\n")
    }
}

/** The shape of a route, north up, without a map so nothing is sent to a map server. */
class RouteView(context: Context, private val track: List<WorkoutGpsPoint>) : View(context) {
    private val dp = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.brand_mint)
        style = Paint.Style.STROKE
        strokeWidth = 3 * dp
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    init {
        contentDescription = "Route drawing, ${track.size} points"
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), (220 * dp).toInt())

    override fun onDraw(canvas: Canvas) {
        if (track.isEmpty()) return
        val squeeze = cos(Math.toRadians(track[0].latitude))
        val xs = track.map { it.longitude * squeeze }
        val ys = track.map { -it.latitude }
        val pad = 16 * dp
        val extent = maxOf(xs.max() - xs.min(), ys.max() - ys.min(), 1e-6)
        val scale = minOf(width, height).minus(2 * pad) / extent
        val midX = (xs.max() + xs.min()) / 2
        val midY = (ys.max() + ys.min()) / 2
        fun x(i: Int) = (width / 2 + (xs[i] - midX) * scale).toFloat()
        fun y(i: Int) = (height / 2 + (ys[i] - midY) * scale).toFloat()
        val path = Path().apply {
            moveTo(x(0), y(0))
            for (i in 1 until track.size) lineTo(x(i), y(i))
        }
        canvas.drawPath(path, line)
    }
}
