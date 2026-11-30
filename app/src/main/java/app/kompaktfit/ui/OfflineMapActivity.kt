package app.kompaktfit.ui

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import app.kompaktfit.KompaktFitApplication
import app.kompaktfit.R
import app.kompaktfit.data.OfflineMapRegionEntity
import app.kompaktfit.domain.MapDownloadPolicy
import app.kompaktfit.tracking.GpsReadinessMonitor
import app.kompaktfit.tracking.TrackingState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    private var refreshRegionId = 0L
    private var downloadBounds: BoundingBox? = null
    private var downloadName = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_offline_map)
        configureMap()
        bindControls()
        observeGps()
        loadRefreshRegion()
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
        findViewById<Button>(R.id.manageOfflineMaps).setOnClickListener {
            startActivity(Intent(this, OfflineMapRegionsActivity::class.java))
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
        downloadBounds = map.boundingBox
        downloadName = findViewById<EditText>(R.id.offlineMapName).text.toString().trim()
        if (downloadName.isBlank()) {
            downloadName = defaultRegionName()
            findViewById<EditText>(R.id.offlineMapName).setText(downloadName)
        }
        setDownloadControls(false)
        val button = findViewById<Button>(R.id.offlineMapDownload)
        button.text = getString(R.string.cancel_download)
        downloadTask = cacheManager.downloadAreaAsyncNoUI(
            this,
            downloadBounds ?: map.boundingBox,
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
                        runOnUiThread {
                            lifecycleScope.launch {
                                saveCompletedRegion()
                                finishDownload(getString(R.string.offline_map_complete))
                            }
                        }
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
            R.id.offlineMapName,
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

    private fun loadRefreshRegion() {
        refreshRegionId = intent.getLongExtra(EXTRA_REGION_ID, 0L)
        if (refreshRegionId == 0L) {
            findViewById<EditText>(R.id.offlineMapName).setText(defaultRegionName())
            return
        }
        lifecycleScope.launch {
            val region = (application as KompaktFitApplication)
                .database.offlineMapDao().region(refreshRegionId)
                ?: return@launch
            findViewById<EditText>(R.id.offlineMapName).setText(region.name)
            map.controller.setZoom(region.zoomMax.toDouble())
            map.controller.setCenter(
                GeoPoint(
                    (region.north + region.south) / 2.0,
                    (region.east + region.west) / 2.0,
                ),
            )
            map.post { refreshEstimate() }
        }
    }

    private suspend fun saveCompletedRegion() {
        val bounds = downloadBounds ?: return
        val app = application as KompaktFitApplication
        val now = System.currentTimeMillis()
        if (refreshRegionId != 0L) {
            val existing = app.database.offlineMapDao().region(refreshRegionId)
            if (existing != null) {
                app.database.offlineMapDao().update(
                    existing.copy(
                        name = downloadName,
                        north = bounds.latNorth,
                        south = bounds.latSouth,
                        west = bounds.lonWest,
                        east = bounds.lonEast,
                        zoomMin = zoomMin,
                        zoomMax = zoomMax,
                        tileCount = tileCount,
                        refreshedAtMillis = now,
                    ),
                )
                return
            }
        }
        app.database.offlineMapDao().insert(
            OfflineMapRegionEntity(
                name = downloadName,
                tileSource = MAPNIK_SOURCE_NAME,
                north = bounds.latNorth,
                south = bounds.latSouth,
                west = bounds.lonWest,
                east = bounds.lonEast,
                zoomMin = zoomMin,
                zoomMax = zoomMax,
                tileCount = tileCount,
                createdAtMillis = now,
                refreshedAtMillis = now,
            ),
        )
    }

    private fun defaultRegionName(): String =
        getString(
            R.string.offline_map_region_default_name,
            SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date()),
        )

    companion object {
        private const val EXTRA_REGION_ID = "region_id"
        private const val MAPNIK_SOURCE_NAME = "OpenStreetMap Mapnik"

        fun refreshIntent(context: Context, region: OfflineMapRegionEntity): Intent =
            Intent(context, OfflineMapActivity::class.java)
                .putExtra(EXTRA_REGION_ID, region.id)
    }
}
