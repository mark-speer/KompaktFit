package app.kompaktfit.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

class CurrentLocationOverlay : Overlay() {
    private var position: GeoPoint? = null
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF000000.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
    }

    fun setPosition(latitude: Double, longitude: Double) {
        position = GeoPoint(latitude, longitude)
    }

    override fun draw(canvas: Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val location = position ?: return
        val point = Point()
        mapView.projection.toPixels(location, point)
        canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), 11f, markerPaint)
        canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), 11f, ringPaint)
        canvas.drawCircle(point.x.toFloat(), point.y.toFloat(), 3f, ringPaint)
    }
}
