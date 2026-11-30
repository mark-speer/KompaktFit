package app.kompaktfit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapDownloadPolicyTest {
    @Test
    fun clampsZoomRangeAndAllowsSmallWifiDownload() {
        val estimate = MapDownloadPolicy.estimate(
            currentZoom = 18.9,
            tileCount = MapDownloadPolicy.MAX_TILE_COUNT,
            wifiConnected = true,
        )

        assertEquals(MapDownloadPolicy.MIN_ZOOM, estimate.zoomMin)
        assertEquals(MapDownloadPolicy.MAX_ZOOM, estimate.zoomMax)
        assertTrue(estimate.allowed)
    }

    @Test
    fun rejectsCellularOrOversizedDownload() {
        assertFalse(
            MapDownloadPolicy.estimate(
                currentZoom = 15.0,
                tileCount = 10,
                wifiConnected = false,
            ).allowed,
        )
        assertFalse(
            MapDownloadPolicy.estimate(
                currentZoom = 15.0,
                tileCount = MapDownloadPolicy.MAX_TILE_COUNT + 1,
                wifiConnected = true,
            ).allowed,
        )
    }

    @Test
    fun estimatesTilesAndCapsLargeAreasWithoutExpandingTheFullSet() {
        val pointArea = MapDownloadPolicy.tileCount(
            north = 47.621,
            south = 47.620,
            west = -122.351,
            east = -122.350,
            zoomMin = 13,
            zoomMax = 15,
        )
        val oversizedArea = MapDownloadPolicy.tileCount(
            north = 60.0,
            south = 0.0,
            west = -120.0,
            east = 120.0,
            zoomMin = 13,
            zoomMax = 16,
        )

        assertTrue(pointArea > 0)
        assertTrue(pointArea <= MapDownloadPolicy.MAX_TILE_COUNT)
        assertEquals(MapDownloadPolicy.MAX_TILE_COUNT + 1, oversizedArea)
    }
}
