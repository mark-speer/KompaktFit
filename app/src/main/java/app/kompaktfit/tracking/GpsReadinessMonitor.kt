package app.kompaktfit.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import app.kompaktfit.domain.GpsReadiness
import app.kompaktfit.domain.GpsReadinessState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class GpsReadinessMonitor(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var satellitesInUse = 0
    private val _state = MutableStateFlow(GpsReadinessState(false))
    val state: StateFlow<GpsReadinessState> = _state.asStateFlow()

    private val listener = LocationListener { location ->
        _state.value = GpsReadiness.evaluate(
            accuracyMeters = location.accuracy.takeIf { location.hasAccuracy() },
            provider = location.provider,
            locationTimestampMillis = location.time,
            nowMillis = System.currentTimeMillis(),
            satellitesInUse = satellitesInUse,
            latitude = location.latitude,
            longitude = location.longitude,
        )
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            satellitesInUse = (0 until status.satelliteCount).count { status.usedInFix(it) }
            _state.value = _state.value.copy(satellitesInUse = satellitesInUse)
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val locationManager = manager ?: return
        if (!hasPermission() || !locationManager.isLocationEnabled) return
        stop()
        locationManager.allProviders
            .filterNot { it == LocationManager.PASSIVE_PROVIDER }
            .filter(locationManager::isProviderEnabled)
            .forEach { provider ->
                locationManager.requestLocationUpdates(provider, 1_000L, 0f, listener, handler.looper)
                locationManager.getLastKnownLocation(provider)?.takeIf {
                    it.time >= System.currentTimeMillis() - GpsReadiness.MAX_READY_AGE_MILLIS
                }?.let(listener::onLocationChanged)
            }
        locationManager.registerGnssStatusCallback(gnssCallback, handler)
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        val locationManager = manager ?: return
        if (hasPermission()) {
            locationManager.removeUpdates(listener)
            locationManager.unregisterGnssStatusCallback(gnssCallback)
        }
    }

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
}
