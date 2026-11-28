package app.kompaktfit.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import app.kompaktfit.domain.ChartPoint
import kotlin.math.max
import kotlin.math.min

class AnalysisChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private var points: List<ChartPoint> = emptyList()
    private var inverse = false
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF000000.toInt()
        strokeWidth = 4f
        style = Paint.Style.STROKE
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF777777.toInt()
        strokeWidth = 1f
        style = Paint.Style.STROKE
    }

    fun setData(value: List<ChartPoint>, higherIsBetter: Boolean = false) {
        points = value
        inverse = !higherIsBetter
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(RectF(1f, 1f, width - 1f, height - 1f), guidePaint)
        if (points.size < 2) return
        listOf(0.25f, 0.5f, 0.75f).forEach { fraction ->
            val y = height * fraction
            canvas.drawLine(0f, y, width.toFloat(), y, guidePaint)
        }
        val minValue = points.minOf { it.value }
        val maxValue = points.maxOf { it.value }
        val range = max(maxValue - minValue, 0.001f)
        val padding = 10f
        val path = Path()
        points.forEachIndexed { index, point ->
            val x = padding + point.progress.coerceIn(0f, 1f) * (width - padding * 2)
            val normalized = (point.value - minValue) / range
            val y = padding + (if (inverse) 1f - normalized else normalized) * (height - padding * 2)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, linePaint)
    }
}
