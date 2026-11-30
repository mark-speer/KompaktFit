package app.kompaktfit.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.views.MapView

object MapAppearance {
    fun configure(map: MapView, interactive: Boolean, maxZoom: Double = 16.0) {
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(interactive)
        map.setBuiltInZoomControls(false)
        map.isTilesScaledToDpi = true
        map.minZoomLevel = 3.0
        map.maxZoomLevel = maxZoom
        map.overlayManager.tilesOverlay.setColorFilter(
            ColorMatrixColorFilter(
                ColorMatrix().apply {
                    setSaturation(0f)
                    postConcat(
                        ColorMatrix(
                            floatArrayOf(
                                1.25f, 0f, 0f, 0f, -20f,
                                0f, 1.25f, 0f, 0f, -20f,
                                0f, 0f, 1.25f, 0f, -20f,
                                0f, 0f, 0f, 1f, 0f,
                            ),
                        ),
                    )
                },
            ),
        )
    }
}
