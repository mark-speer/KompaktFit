package app.kompaktfit.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import app.kompaktfit.data.TrackPointEntity
import kotlin.math.max
import kotlin.math.min

class RoutePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private var points: List<TrackPointEntity> = emptyList()
    private val routePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF000000.toInt()
        strokeWidth = 5f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF000000.toInt()
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF000000.toInt()
        strokeWidth = 2f
        style = Paint.Style.STROKE
    }
    private val finishHolePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
    }

    fun setPoints(value: List<TrackPointEntity>) {
        points = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val border = RectF(1f, 1f, width - 1f, height - 1f)
        canvas.drawRect(border, borderPaint)
        if (points.size < 2) return

        val minLatitude = points.minOf { it.latitude }
        val maxLatitude = points.maxOf { it.latitude }
        val minLongitude = points.minOf { it.longitude }
        val maxLongitude = points.maxOf { it.longitude }
        val latitudeRange = max(maxLatitude - minLatitude, 0.000001)
        val longitudeRange = max(maxLongitude - minLongitude, 0.000001)
        val longitudeScale = kotlin.math.cos(Math.toRadians((minLatitude + maxLatitude) / 2))
            .let { min(1.0, max(0.2, kotlin.math.abs(it))) }
        val padding = 18f
        val availableWidth = width - padding * 2
        val availableHeight = height - padding * 2
        val scale = min(
            availableWidth / (longitudeRange * longitudeScale).toFloat(),
            availableHeight / latitudeRange.toFloat(),
        )
        val contentWidth = (longitudeRange * longitudeScale * scale).toFloat()
        val contentHeight = (latitudeRange * scale).toFloat()
        val left = (width - contentWidth) / 2f
        val top = (height - contentHeight) / 2f

        val path = android.graphics.Path()
        points.forEachIndexed { index, point ->
            val x = left + (((point.longitude - minLongitude) * longitudeScale * scale)).toFloat()
            val y = top + ((maxLatitude - point.latitude) * scale).toFloat()
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        canvas.drawPath(path, routePaint)
        val first = points.first()
        val last = points.last()
        drawMarker(canvas, first, minLatitude, minLongitude, maxLatitude, longitudeScale, scale, left, top, false)
        drawMarker(canvas, last, minLatitude, minLongitude, maxLatitude, longitudeScale, scale, left, top, true)
    }

    private fun drawMarker(
        canvas: Canvas,
        point: TrackPointEntity,
        minLatitude: Double,
        minLongitude: Double,
        maxLatitude: Double,
        longitudeScale: Double,
        scale: Float,
        left: Float,
        top: Float,
        finish: Boolean,
    ) {
        val x = left + (((point.longitude - minLongitude) * longitudeScale * scale)).toFloat()
        val y = top + ((maxLatitude - point.latitude) * scale).toFloat()
        canvas.drawCircle(x, y, if (finish) 8f else 6f, markerPaint)
        if (finish) {
            canvas.drawCircle(x, y, 3.5f, finishHolePaint)
        }
    }
}
