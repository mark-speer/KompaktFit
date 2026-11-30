package app.kompaktfit.domain

import app.kompaktfit.data.OfflineMapRegionEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineMapRegionsTest {
    @Test
    fun detectsGeographicAndZoomOverlap() {
        val region = region(1, south = 10.0, west = 10.0)
        val overlapping = region(2, south = 10.5, west = 10.5)

        assertTrue(OfflineMapRegions.overlaps(region, listOf(overlapping)))
    }

    @Test
    fun ignoresOwnRecordAndDisjointGeometryOrZoom() {
        val region = region(1)
        val distant = region(2, south = 20.0, west = 20.0)
        val differentZoom = region(3, zoomMin = 17, zoomMax = 18)

        assertFalse(OfflineMapRegions.overlaps(region, listOf(region, distant, differentZoom)))
    }

    private fun region(
        id: Long,
        south: Double = 0.0,
        west: Double = 0.0,
        zoomMin: Int = 13,
        zoomMax: Int = 16,
    ) = OfflineMapRegionEntity(
        id = id,
        name = "Region $id",
        tileSource = "Mapnik",
        north = south + 2.0,
        south = south,
        west = west,
        east = west + 2.0,
        zoomMin = zoomMin,
        zoomMax = zoomMax,
        tileCount = 100,
        createdAtMillis = 1_000,
        refreshedAtMillis = 1_000,
    )
}
