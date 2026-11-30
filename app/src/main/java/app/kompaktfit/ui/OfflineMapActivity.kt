package app.kompaktfit.ui

import android.app.AlertDialog
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.kompaktfit.R
import app.kompaktfit.domain.MapDownloadPolicy
import app.kompaktfit.tracking.GpsReadinessMonitor
import app.kompaktfit.tracking.TrackingState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView

class OfflineMapActivity : AppCompatActivity() {
    private val gpsReadiness by lazy { GpsReadinessMonitor(this) }
    private lateinit var map: MapView
    private lateinit var cacheManager: CacheManager
    private lateinit var locationOverlay: CurrentLocationOverlay
    private var currentLocation: GeoPoint? = null
    private var downloadTask: CacheManager.CacheManagerTask? = null
    private var tileCount = 0
    private var zoomMin = MapDownloadPolicy.MIN_ZOOM
    private var zoomMax = 15
    private var downloadCancelled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_offline_map)
        configureMap()
        bindControls()
        observeGps()
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (downloadTask != null) {
                        cancelDownload(showMessage = true)
                    } else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            },
        )
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
        gpsReadiness.start()
        refreshEstimate()
    }

    override fun onPause() {
        cancelDownload(showMessage = false)
        gpsReadiness.stop()
        map.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        cancelDownload(showMessage = false)
        map.onDetach()
        super.onDestroy()
    }

    private fun configureMap() {
        map = findViewById(R.id.offlineMap)
        MapAppearance.configure(map, interactive = false)
        map.controller.setZoom(15.0)
        locationOverlay = CurrentLocationOverlay()
        map.overlays.add(locationOverlay)
        cacheManager = CacheManager(map)
    }

    private fun bindControls() {
        findViewById<Button>(R.id.offlineMapZoomOut).setOnClickListener {
            map.controller.zoomTo(map.zoomLevelDouble - 1.0)
            map.post { refreshEstimate() }
        }
        findViewById<Button>(R.id.offlineMapZoomIn).setOnClickListener {
            map.controller.zoomTo(map.zoomLevelDouble + 1.0)
            map.post { refreshEstimate() }
        }
        findViewById<Button>(R.id.offlineMapRecenter).setOnClickListener {
            currentLocation?.let(map.controller::setCenter)
            map.post { refreshEstimate() }
        }
        findViewById<Button>(R.id.offlineMapNorth).setOnClickListener { pan(1.0, 0.0) }
        findViewById<Button>(R.id.offlineMapSouth).setOnClickListener { pan(-1.0, 0.0) }
        findViewById<Button>(R.id.offlineMapWest).setOnClickListener { pan(0.0, -1.0) }
        findViewById<Button>(R.id.offlineMapEast).setOnClickListener { pan(0.0, 1.0) }
        findViewById<Button>(R.id.offlineMapDownload).setOnClickListener {
            if (downloadTask != null) cancelDownload(showMessage = true) else confirmDownload()
        }
    }

    private fun pan(latitudeDirection: Double, longitudeDirection: Double) {
        val bounds = map.boundingBox
        val latitudeStep = (bounds.latNorth - bounds.latSouth) / 3.0
        val longitudeStep = (bounds.lonEast - bounds.lonWest) / 3.0
        val center = map.mapCenter
        map.controller.setCenter(
            GeoPoint(
                (center.latitude + latitudeStep * latitudeDirection).coerceIn(-85.0, 85.0),
                center.longitude + longitudeStep * longitudeDirection,
            ),
        )
        map.post { refreshEstimate() }
    }

    private fun observeGps() {
        lifecycleScope.launch {
            gpsReadiness.state.collectLatest { state ->
                val latitude = state.latitude
                val longitude = state.longitude
                if (latitude != null && longitude != null) {
                    currentLocation = GeoPoint(latitude, longitude)
                    locationOverlay.setPosition(latitude, longitude)
                    if (state.ready && map.mapCenter.latitude == 0.0 && map.mapCenter.longitude == 0.0) {
                        map.controller.setCenter(currentLocation)
                    }
                    map.invalidate()
                }
            }
        }
    }

    private fun refreshEstimate() {
        if (downloadTask != null) return
        val bounds = map.boundingBox
        val selectedMaxZoom = map.zoomLevelDouble.toInt().coerceIn(
            MapDownloadPolicy.MIN_ZOOM,
            MapDownloadPolicy.MAX_ZOOM,
        )
        tileCount = MapDownloadPolicy.tileCount(
            north = bounds.latNorth,
            south = bounds.latSouth,
            west = bounds.lonWest,
            east = bounds.lonEast,
            zoomMin = MapDownloadPolicy.MIN_ZOOM,
            zoomMax = selectedMaxZoom,
        )
        val estimate = MapDownloadPolicy.estimate(map.zoomLevelDouble, tileCount, hasValidatedWifi())
        zoomMin = estimate.zoomMin
        zoomMax = estimate.zoomMax
        val status = findViewById<TextView>(R.id.offlineMapStatus)
        status.text = when {
            !hasValidatedWifi() -> getString(R.string.offline_map_wifi_required)
            tileCount > MapDownloadPolicy.MAX_TILE_COUNT ->
                getString(R.string.offline_map_too_large, tileCount, MapDownloadPolicy.MAX_TILE_COUNT)
            else -> getString(
                R.string.offline_map_estimate,
                tileCount,
                estimate.approximateBytes / 1_000_000.0,
                zoomMin,
                zoomMax,
            )
        }
        findViewById<Button>(R.id.offlineMapDownload).isEnabled = estimate.allowed
    }

    private fun confirmDownload() {
        refreshEstimate()
        if (TrackingState.snapshot.value.state?.isActive == true) {
            showToast(getString(R.string.offline_map_tracking_active))
            return
        }
        if (!hasValidatedWifi()) {
            showToast(getString(R.string.offline_map_wifi_required))
            return
        }
        if (tileCount !in 1..MapDownloadPolicy.MAX_TILE_COUNT) {
            showToast(
                getString(R.string.offline_map_too_large, tileCount, MapDownloadPolicy.MAX_TILE_COUNT),
            )
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.download_offline_map)
            .setMessage(getString(R.string.offline_map_confirm, tileCount))
            .setPositiveButton(R.string.download) { _, _ -> startDownload() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun startDownload() {
        downloadCancelled = false
        setDownloadControls(false)
        val button = findViewById<Button>(R.id.offlineMapDownload)
        button.text = getString(R.string.cancel_download)
        downloadTask = cacheManager.downloadAreaAsyncNoUI(
            this,
            map.boundingBox,
            zoomMin,
            zoomMax,
            object : CacheManager.CacheManagerCallback {
                override fun downloadStarted() {
                    runOnUiThread { updateDownloadProgress(0) }
                }

                override fun setPossibleTilesInArea(total: Int) = Unit

                override fun updateProgress(
                    progress: Int,
                    currentZoomLevel: Int,
                    zoomMin: Int,
                    zoomMax: Int,
                ) {
                    runOnUiThread { updateDownloadProgress(progress) }
                }

                override fun onTaskComplete() {
                    if (!downloadCancelled) {
                        runOnUiThread { finishDownload(getString(R.string.offline_map_complete)) }
                    }
                }

                override fun onTaskFailed(errors: Int) {
                    if (!downloadCancelled) {
                        runOnUiThread {
                            finishDownload(getString(R.string.offline_map_failed, errors))
                        }
                    }
                }
            },
        )
    }

    private fun updateDownloadProgress(progress: Int) {
        findViewById<TextView>(R.id.offlineMapStatus).text =
            getString(R.string.offline_map_progress, progress, tileCount)
    }

    private fun finishDownload(message: String) {
        downloadTask = null
        setDownloadControls(true)
        findViewById<Button>(R.id.offlineMapDownload).text =
            getString(R.string.download_offline_map)
        showToast(message)
        refreshEstimate()
    }

    private fun cancelDownload(showMessage: Boolean) {
        val task = downloadTask ?: return
        downloadCancelled = true
        downloadTask = null
        task.cancel(true)
        setDownloadControls(true)
        findViewById<Button>(R.id.offlineMapDownload).text =
            getString(R.string.download_offline_map)
        if (showMessage) showToast(getString(R.string.offline_map_cancelled))
        refreshEstimate()
    }

    private fun setDownloadControls(enabled: Boolean) {
        listOf(
            R.id.offlineMapZoomOut,
            R.id.offlineMapZoomIn,
            R.id.offlineMapRecenter,
            R.id.offlineMapNorth,
            R.id.offlineMapSouth,
            R.id.offlineMapWest,
            R.id.offlineMapEast,
        ).forEach { findViewById<Button>(it).isEnabled = enabled }
        findViewById<Button>(R.id.offlineMapDownload).isEnabled = true
    }

    private fun hasValidatedWifi(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }
}
