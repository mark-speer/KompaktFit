package app.kompaktfit.domain

import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan
import kotlin.math.PI

data class MapDownloadEstimate(
    val zoomMin: Int,
    val zoomMax: Int,
    val tileCount: Int,
    val approximateBytes: Long,
    val allowed: Boolean,
)

object MapDownloadPolicy {
    fun tileCount(
        north: Double,
        south: Double,
        west: Double,
        east: Double,
        zoomMin: Int,
        zoomMax: Int,
    ): Int {
        var total = 0L
        for (zoom in zoomMin..zoomMax) {
            val tileSize = 1 shl zoom
            val westTile = longitudeTile(west, tileSize)
            val eastTile = longitudeTile(east, tileSize)
            val northTile = latitudeTile(north, tileSize)
            val southTile = latitudeTile(south, tileSize)
            val columns = (eastTile - westTile).coerceAtLeast(0) + 1L
            val rows = (southTile - northTile).coerceAtLeast(0) + 1L
            total += columns * rows
            if (total > MAX_TILE_COUNT) return MAX_TILE_COUNT + 1
        }
        return total.toInt()
    }

    fun estimate(currentZoom: Double, tileCount: Int, wifiConnected: Boolean): MapDownloadEstimate {
        val zoomMax = currentZoom.toInt().coerceIn(MIN_ZOOM, MAX_ZOOM)
        return MapDownloadEstimate(
            zoomMin = MIN_ZOOM,
            zoomMax = zoomMax,
            tileCount = tileCount,
            approximateBytes = tileCount * APPROXIMATE_TILE_BYTES,
            allowed = wifiConnected && tileCount in 1..MAX_TILE_COUNT,
        )
    }

    const val MIN_ZOOM = 13
    const val MAX_ZOOM = 16
    const val MAX_TILE_COUNT = 1_200
    const val APPROXIMATE_TILE_BYTES = 30_000L

    private fun longitudeTile(longitude: Double, tileSize: Int): Long {
        val normalized = ((longitude + 180.0) % 360.0 + 360.0) % 360.0
        return floor(normalized / 360.0 * tileSize).toLong()
            .coerceIn(0, tileSize - 1L)
    }

    private fun latitudeTile(latitude: Double, tileSize: Int): Long {
        val clamped = latitude.coerceIn(-85.05112878, 85.05112878)
        val radians = clamped * PI / 180.0
        val mercator = ln(tan(radians) + 1.0 / kotlin.math.cos(radians))
        return floor((1.0 - mercator / PI) / 2.0 * tileSize).toLong()
            .coerceIn(0, tileSize - 1L)
    }
}
