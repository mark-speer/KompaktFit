package app.kompaktfit.domain

import app.kompaktfit.data.OfflineMapRegionEntity
import kotlin.math.max
import kotlin.math.min

object OfflineMapRegions {
    fun overlaps(
        candidate: OfflineMapRegionEntity,
        others: List<OfflineMapRegionEntity>,
    ): Boolean = others.any { other ->
        other.id != candidate.id &&
            candidate.zoomMin <= other.zoomMax &&
            other.zoomMin <= candidate.zoomMax &&
            max(candidate.south, other.south) <= min(candidate.north, other.north) &&
            max(candidate.west, other.west) <= min(candidate.east, other.east)
    }
}
