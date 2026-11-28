package app.kompaktfit.tracking

import app.kompaktfit.domain.RunState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TrackingSnapshot(
    val runId: Long? = null,
    val state: RunState? = null,
    val elapsedMillis: Long = 0,
    val movingMillis: Long = 0,
    val distanceMeters: Double = 0.0,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val currentSpeedMetersPerSecond: Double? = null,
    val accuracyMeters: Float? = null,
    val acceptedPoints: Int = 0,
    val gpsStatusMessage: String? = null,
    val provider: String? = null,
    val satellitesInUse: Int = 0,
    val heartRateBpm: Int? = null,
    val cadenceRpm: Int? = null,
    val error: String? = null,
)

object TrackingState {
    private val mutableSnapshot = MutableStateFlow(TrackingSnapshot())
    val snapshot: StateFlow<TrackingSnapshot> = mutableSnapshot.asStateFlow()

    fun update(value: TrackingSnapshot) {
        mutableSnapshot.value = value
    }
}
