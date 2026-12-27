package com.pimentel.band9uploader.health

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import com.pimentel.band9uploader.R
import kotlin.math.abs

/** Draws one [HealthChart]. Touching it reports the nearest mark's label through [onPick]. */
class HealthChartView(context: Context, private val chart: HealthChart, private val onPick: (String?) -> Unit) : View(context) {
    private val dp = resources.displayMetrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.brand_mint)
        strokeWidth = 2 * dp
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val grid = Paint().apply { color = context.getColor(R.color.stroke_subtle); strokeWidth = dp }
    private val cursor = Paint().apply { color = context.getColor(R.color.text_secondary); strokeWidth = dp }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.text_secondary)
        textSize = 11 * resources.displayMetrics.scaledDensity
    }
    private val path = Path()
    private var picked: Mark? = null

    private val left = chart.yTicks.maxOfOrNull { text.measureText(it.second) }.let { (it ?: 0f) + 8 * dp }
    private val plotTop = 8 * dp
    private val plotRight get() = width - 8 * dp
    private val plotBottom get() = height - text.textSize - 8 * dp

    init {
        contentDescription = "${chart.title} chart. " + chart.marks.let { m ->
            // A minute-by-minute line would take minutes to read aloud; the headline covers it.
            if (m.size <= 24) m.joinToString("; ") { it.label } else chart.headline
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), (132 * dp).toInt())

    private fun px(f: Float) = left + f * (plotRight - left)
    private fun py(v: Float) = plotBottom - (v - chart.yMin) / (chart.yMax - chart.yMin) * (plotBottom - plotTop)

    override fun onDraw(canvas: Canvas) {
        for ((v, label) in chart.yTicks) {
            canvas.drawLine(left, py(v), plotRight, py(v), grid)
            canvas.drawText(label, 0f, py(v) + text.textSize / 3, text)
        }
        for ((f, label) in chart.xTicks) {
            val w = text.measureText(label)
            canvas.drawText(label, (px(f) - w / 2).coerceIn(left, plotRight - w + 8 * dp), height - 2 * dp, text)
        }
        when (chart.style) {
            ChartStyle.BARS, ChartStyle.SPANS -> for (m in chart.marks) drawBar(canvas, m)
            ChartStyle.DOTS -> for (m in chart.marks) canvas.drawCircle(px(m.from), py(m.high), 2.5f * dp, ink)
            ChartStyle.LINE -> drawLine(canvas)
        }
        picked?.let {
            val x = px((it.from + it.to) / 2)
            canvas.drawLine(x, plotTop, x, plotBottom, cursor)
            if (chart.style == ChartStyle.LINE || chart.style == ChartStyle.DOTS) canvas.drawCircle(x, py(it.high), 4 * dp, ink)
        }
    }

    private fun drawBar(canvas: Canvas, m: Mark) {
        val gap = minOf(dp, (px(m.to) - px(m.from)) / 4)
        var l = px(m.from) + gap
        var r = px(m.to) - gap
        val maxWidth = 24 * dp
        if (chart.style == ChartStyle.BARS && r - l > maxWidth) {
            val c = (l + r) / 2
            l = c - maxWidth / 2
            r = c + maxWidth / 2
        }
        if (chart.yMin == 0f && m.high == 0f) return
        val b = py(m.low)
        val t = minOf(py(m.high), b - 2 * dp)
        val radius = minOf(4 * dp, (r - l) / 2, (b - t) / 2)
        val bottomRadius = if (m.low == chart.yMin) 0f else radius
        path.rewind()
        path.addRoundRect(l, t, r, b,
            floatArrayOf(radius, radius, radius, radius, bottomRadius, bottomRadius, bottomRadius, bottomRadius), Path.Direction.CW)
        ink.style = Paint.Style.FILL
        canvas.drawPath(path, ink)
    }

    private fun drawLine(canvas: Canvas) {
        var prev: Mark? = null
        for ((i, m) in chart.marks.withIndex()) {
            val p = prev
            val joined = p != null && m.from - p.from <= MAX_GAP
            if (joined) canvas.drawLine(px(p!!.from), py(p.high), px(m.from), py(m.high), ink)
            val next = chart.marks.getOrNull(i + 1)
            if (!joined && (next == null || next.from - m.from > MAX_GAP)) canvas.drawCircle(px(m.from), py(m.high), 2 * dp, ink)
            prev = m
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (chart.marks.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val f = (event.x - left) / (plotRight - left)
                pick(chart.marks.minBy { if (f in it.from..it.to) 0f else minOf(abs(it.from - f), abs(it.to - f)) })
            }
            MotionEvent.ACTION_UP -> performClick()
            // The page started scrolling.
            MotionEvent.ACTION_CANCEL -> pick(null)
        }
        return true
    }

    private fun pick(mark: Mark?) {
        if (mark == picked) return
        picked = mark
        onPick(mark?.label)
        invalidate()
    }

    private companion object {
        /** 45 minutes of a day: the band measures at most every 30, so a longer gap means "not worn". */
        const val MAX_GAP = 45f / 1440f
    }
}
