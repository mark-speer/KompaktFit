package app.kompaktfit.ui

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.kompaktfit.KompaktFitApplication
import app.kompaktfit.R
import app.kompaktfit.domain.RunMath
import app.kompaktfit.domain.ActivityType
import app.kompaktfit.domain.GpsReadinessState
import app.kompaktfit.tracking.GpsReadinessMonitor
import app.kompaktfit.backup.PortableBackup
import android.net.Uri
import app.kompaktfit.domain.RunState
import app.kompaktfit.fit.FitExporter
import app.kompaktfit.tracking.RunTrackingService
import app.kompaktfit.tracking.TrackingSnapshot
import app.kompaktfit.tracking.TrackingState
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private val app by lazy { application as KompaktFitApplication }
    private var pendingStart = false
    private var pendingBluetooth = false
    private var lastExportedRunId: Long? = null
    private var recoveryShown = false
    private var activityResumed = false
    private var captureMapStarted = false
    private var captureMapCentered = false
    private var lastCaptureMapUpdateMillis = 0L
    private lateinit var captureMap: MapView
    private lateinit var currentLocationOverlay: CurrentLocationOverlay
    private val gpsReadiness by lazy { GpsReadinessMonitor(this) }
    private var readinessState = GpsReadinessState(false)
    private val selectFitFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                contentResolver.takePersistableUriPermission(uri, flags)
                app.preferences.fitFolderUri = uri
                render(TrackingState.snapshot.value)
                showToast(getString(R.string.fit_folder_selected, readableUri(uri)))
            } catch (exception: Exception) {
                showToast(getString(R.string.fit_folder_failed, exception.message ?: "unavailable"))
            }
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions ->
        if (pendingStart) {
            pendingStart = false
            if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
                startRun()
            } else {
                showToast(getString(R.string.permission_required))
            }
        }
        if (pendingBluetooth) {
            pendingBluetooth = false
            if (permissions[Manifest.permission.BLUETOOTH_CONNECT] == true &&
                permissions[Manifest.permission.BLUETOOTH_SCAN] == true
            ) {
                scanForSensor()
            } else {
                showToast(getString(R.string.bluetooth_permission_required))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        configureCaptureMap()
        bindButtons()
        observeTracking()
        observeGpsReadiness()
    }

    override fun onResume() {
        super.onResume()
        activityResumed = true
        gpsReadiness.start()
        updateCaptureMapLifecycle()
        checkRecovery()
    }

    override fun onPause() {
        activityResumed = false
        gpsReadiness.stop()
        stopCaptureMap()
        super.onPause()
    }

    override fun onDestroy() {
        captureMap.onDetach()
        super.onDestroy()
    }

    private fun configureCaptureMap() {
        captureMap = findViewById(R.id.captureMap)
        currentLocationOverlay = CurrentLocationOverlay()
        MapAppearance.configure(captureMap, interactive = false)
        captureMap.overlays.add(currentLocationOverlay)
        captureMap.controller.setZoom(16.0)
    }

    private fun bindButtons() {
        findViewById<Button>(R.id.activityButton).text = app.preferences.activityType.displayName
        findViewById<Button>(R.id.activityButton).setOnClickListener { selectActivityType() }
        findViewById<Button>(R.id.startButton).setOnClickListener { requestStart() }
        findViewById<Button>(R.id.pauseButton).setOnClickListener {
            sendServiceAction(RunTrackingService.ACTION_PAUSE)
        }
        findViewById<Button>(R.id.lapButton).setOnClickListener {
            sendServiceAction(RunTrackingService.ACTION_LAP)
        }
        findViewById<Button>(R.id.resumeButton).setOnClickListener {
            sendServiceAction(RunTrackingService.ACTION_RESUME)
        }
        findViewById<Button>(R.id.finishButton).setOnClickListener {
            sendServiceAction(RunTrackingService.ACTION_FINISH)
        }
        findViewById<Button>(R.id.discardButton).setOnClickListener { confirmDiscard() }
        findViewById<Button>(R.id.historyButton).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        findViewById<Button>(R.id.dashboardButton).setOnClickListener {
            startActivity(Intent(this, DashboardActivity::class.java))
        }
        findViewById<Button>(R.id.settingsButton).setOnClickListener { showSettings() }
        findViewById<Button>(R.id.offlineMapButton).setOnClickListener {
            startActivity(Intent(this, OfflineMapActivity::class.java))
        }
    }

    private fun observeTracking() {
        lifecycleScope.launch {
            TrackingState.snapshot.collectLatest { snapshot ->
                render(snapshot)
                if (snapshot.error != null) showToast(snapshot.error)
                val runId = snapshot.runId
                if (snapshot.state == RunState.FINISHED &&
                    runId != null &&
                    lastExportedRunId != runId
                ) {
                    lastExportedRunId = runId
                    exportFinishedRun(runId)
                }

            }
        }
    }

    private fun observeGpsReadiness() {
        lifecycleScope.launch {
            gpsReadiness.state.collectLatest { state ->
                readinessState = state
                if (TrackingState.snapshot.value.state?.isActive != true) {
                    val detail = when {
                        !state.ready && state.accuracyMeters != null ->
                            "GPS accuracy ${state.accuracyMeters.toInt()} m; waiting for a current fix"
                        state.ready ->
                            "GPS ready · ${state.accuracyMeters?.toInt()} m · ${state.satellitesInUse} sats"
                        else -> "GPS: acquiring fix"
                    }
                    findViewById<TextView>(R.id.sensorValue).text = detail
                    renderCaptureLocation(state)
                }
            }
        }
    }

    private fun render(snapshot: TrackingSnapshot) {
        val preferences = app.preferences
        val state = snapshot.state
        val isMetric = preferences.metricUnits
        val distance = if (isMetric) snapshot.distanceMeters / 1_000.0 else snapshot.distanceMeters / 1_609.344
        val pace = if (isMetric) {
            RunMath.paceSecondsPerKilometer(snapshot.distanceMeters, snapshot.movingMillis)
        } else {
            RunMath.paceSecondsPerMile(snapshot.distanceMeters, snapshot.movingMillis)
        }
        findViewById<TextView>(R.id.statusText).text = when (state) {
            null, RunState.FINISHED -> getString(R.string.ready)
            RunState.RUNNING -> if (snapshot.error == null) "Recording" else snapshot.error
            RunState.PAUSED -> getString(R.string.paused)
            RunState.AUTO_PAUSED -> getString(R.string.auto_paused)
        }
        findViewById<TextView>(R.id.durationValue).text = RunMath.formatDuration(snapshot.elapsedMillis)
        findViewById<TextView>(R.id.distanceValue).text = "%.2f".format(distance)
        findViewById<TextView>(R.id.paceValue).text = RunMath.formatPace(pace)
        findViewById<TextView>(R.id.distanceLabel).text =
            if (isMetric) "DISTANCE (km)" else "DISTANCE (mi)"
        findViewById<TextView>(R.id.paceLabel).text =
            if (isMetric) "PACE (/km)" else "PACE (/mi)"

        val gps = when (snapshot.accuracyMeters) {
            null -> getString(R.string.gps_waiting)
            in 0f..10f -> getString(R.string.gps_good)
            in 10f..20f -> getString(R.string.gps_fair)
            else -> getString(R.string.gps_poor)
        }
        val source = snapshot.provider?.let { " · $it" } ?: ""
        val satellites = snapshot.satellitesInUse.takeIf { it > 0 }?.let { " · $it sats" } ?: ""
        val gpsDetail = snapshot.gpsStatusMessage
            ?: "$gps$source$satellites · ${snapshot.acceptedPoints} points"
        findViewById<TextView>(R.id.sensorValue).text =
            "GPS: $gpsDetail · HR: ${snapshot.heartRateBpm?.toString() ?: "—"} · " +
                "CAD: ${snapshot.cadenceRpm?.toString() ?: "—"}"
        findViewById<TextView>(R.id.exportLocation).text =
            "FIT files: " + (readableUri(app.preferences.fitFolderUri) ?: "Documents/KompaktFit")

        val active = state?.isActive == true
        findViewById<View>(R.id.startButton).visibility = if (active) View.GONE else View.VISIBLE
        findViewById<View>(R.id.activityButton).visibility = if (active) View.GONE else View.VISIBLE
        findViewById<View>(R.id.pauseButton).visibility =
            if (state == RunState.RUNNING) View.VISIBLE else View.GONE
        findViewById<View>(R.id.lapButton).visibility =
            if (state == RunState.RUNNING) View.VISIBLE else View.GONE
        findViewById<View>(R.id.resumeButton).visibility =
            if (state == RunState.PAUSED || state == RunState.AUTO_PAUSED) View.VISIBLE else View.GONE
        findViewById<View>(R.id.finishButton).visibility = if (active) View.VISIBLE else View.GONE
        findViewById<View>(R.id.discardButton).visibility = if (active) View.VISIBLE else View.GONE
        findViewById<View>(R.id.dashboardButton).visibility = if (active) View.GONE else View.VISIBLE
        findViewById<View>(R.id.locationMapPanel).visibility = if (active) View.GONE else View.VISIBLE
        findViewById<View>(R.id.offlineMapButton).visibility = if (active) View.GONE else View.VISIBLE
        listOf(
            R.id.durationValue,
            R.id.durationLabel,
            R.id.distanceValue,
            R.id.distanceLabel,
            R.id.paceValue,
            R.id.paceLabel,
        ).forEach { viewId ->
            findViewById<View>(viewId).visibility = if (active) View.VISIBLE else View.GONE
        }
        updateCaptureMapLifecycle()
    }

    private fun updateCaptureMapLifecycle() {
        val active = TrackingState.snapshot.value.state?.isActive == true
        if (activityResumed && !active && !captureMapStarted) {
            captureMap.tileProvider.setUseDataConnection(true)
            captureMap.onResume()
            captureMapStarted = true
            renderCaptureLocation(readinessState)
        } else if (active) {
            stopCaptureMap()
        }
    }

    private fun stopCaptureMap() {
        if (!captureMapStarted) return
        captureMap.tileProvider.setUseDataConnection(false)
        captureMap.onPause()
        captureMapStarted = false
        captureMapCentered = false
    }

    private fun renderCaptureLocation(state: GpsReadinessState) {
        val latitude = state.latitude
        val longitude = state.longitude
        val status = findViewById<TextView>(R.id.captureMapStatus)
        if (latitude == null || longitude == null) {
            status.text = getString(R.string.capture_map_waiting)
            return
        }
        val now = System.currentTimeMillis()
        if (!captureMapCentered || now - lastCaptureMapUpdateMillis >= CAPTURE_MAP_UPDATE_MILLIS) {
            lastCaptureMapUpdateMillis = now
            currentLocationOverlay.setPosition(latitude, longitude)
            if (!captureMapCentered) {
                captureMap.controller.setCenter(GeoPoint(latitude, longitude))
                captureMapCentered = true
            }
            captureMap.invalidate()
        }
        val accuracy = state.accuracyMeters?.toInt()?.let { "$it m" } ?: "unknown"
        val locationMessage = if (state.ready) {
            getString(R.string.capture_map_ready, accuracy)
        } else {
            getString(R.string.capture_map_refining, accuracy)
        }
        status.text = if (hasInternet()) {
            locationMessage
        } else {
            "$locationMessage · ${getString(R.string.capture_map_cached_only)}"
        }
    }

    private fun hasInternet(): Boolean {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun requestStart() {
        val required = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (required.isNotEmpty()) {
            pendingStart = true
            permissionLauncher.launch(required.toTypedArray())
        } else {
            if (readinessState.ready) {
                startRun()
            } else {
                AlertDialog.Builder(this)
                    .setTitle(R.string.wait_for_gps)
                    .setMessage(R.string.start_without_gps)
                    .setPositiveButton(R.string.start_anyway) { _, _ -> startRun() }
                    .setNegativeButton(R.string.keep_waiting, null)
                    .show()
            }
        }
    }

    private fun selectActivityType() {
        val types = ActivityType.entries
        AlertDialog.Builder(this)
            .setTitle(R.string.choose_activity)
            .setItems(types.map { it.displayName }.toTypedArray()) { _, index ->
                val selected = types[index]
                app.preferences.activityType = selected
                findViewById<Button>(R.id.activityButton).text = selected.displayName
            }
            .show()
    }

    private fun startRun() {
        val locationManager = getSystemService(LocationManager::class.java)
        if (locationManager?.isLocationEnabled != true) {
            showToast(getString(R.string.location_disabled))
            return
        }
        sendServiceAction(RunTrackingService.ACTION_START)
    }

    private fun checkRecovery() {
        if (recoveryShown || TrackingState.snapshot.value.state?.isActive == true) return
        recoveryShown = true
        lifecycleScope.launch {
            val active = withContext(Dispatchers.IO) { app.database.runDao().activeRun() }
            if (active == null) return@launch
            AlertDialog.Builder(this@MainActivity)
                .setTitle(R.string.recover_run_title)
                .setMessage(R.string.recover_run_message)
                .setPositiveButton(R.string.continue_run) { _, _ ->
                    sendServiceAction(RunTrackingService.ACTION_CONTINUE)
                }
                .setNegativeButton(R.string.save_available) { _, _ ->
                    lifecycleScope.launch { exportFinishedRun(active.id) }
                }
                .setNeutralButton(R.string.discard) { _, _ ->
                    lifecycleScope.launch(Dispatchers.IO) { app.database.runDao().deleteRun(active) }
                }
                .show()
        }
    }

    private fun exportFinishedRun(runId: Long) {
        lifecycleScope.launch {
            try {
                val data = withContext(Dispatchers.IO) { app.database.runDao().runWithPoints(runId) }
                    ?: throw IllegalStateException("Run was not found")
                if (data.points.isEmpty()) {
                    showToast(getString(R.string.finish_without_points))
                    return@launch
                }
                if (data.run.state != RunState.FINISHED.name) {
                    val finished = data.run.copy(
                        state = RunState.FINISHED.name,
                        finishedAtMillis = data.run.finishedAtMillis ?: System.currentTimeMillis(),
                    )
                    withContext(Dispatchers.IO) { app.database.runDao().updateRun(finished) }
                }
                val result = FitExporter(this@MainActivity).export(data.copy(run = data.run.copy(
                    state = RunState.FINISHED.name,
                    finishedAtMillis = data.run.finishedAtMillis ?: System.currentTimeMillis(),
                )))
                withContext(Dispatchers.IO) {
                    app.database.runDao().run(runId)?.let { run ->
                        app.database.runDao().updateRun(run.copy(exportDisplayName = result.displayName))
                    }
                }
                TrackingState.update(TrackingSnapshot())
                backupAfterFinish()
                showToast(getString(R.string.export_success) + " " + getString(R.string.fit_folder))
            } catch (exception: Exception) {
                showToast(getString(R.string.export_failed, exception.message ?: "unknown error"))
            }

        }
    }

    private suspend fun backupAfterFinish() {
        try {
            PortableBackup(this, app.database).export()
        } catch (exception: Exception) {
            showToast(getString(R.string.backup_after_finish_failed, exception.message ?: "unknown error"))
        }
    }

    private fun confirmDiscard() {
        AlertDialog.Builder(this)
            .setTitle(R.string.confirm_discard_title)
            .setMessage(R.string.confirm_discard_message)
            .setPositiveButton(R.string.discard) { _, _ ->
                sendServiceAction(RunTrackingService.ACTION_DISCARD)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showSettings() {
        val options = arrayOf(
            getString(if (app.preferences.metricUnits) R.string.use_imperial else R.string.use_metric),
            getString(if (app.preferences.autoPause) R.string.disable_auto_pause else R.string.enable_auto_pause),
            getString(R.string.connect_sensor),
            getString(R.string.default_fit_file_location) +
                ": " + (readableUri(app.preferences.fitFolderUri) ?: getString(R.string.default_documents_folder)),
            getString(R.string.auto_pause_for_activity, app.preferences.activityType.displayName) +
                ": " + if (app.preferences.autoPause(app.preferences.activityType)) "On" else "Off",
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.settings)
            .setItems(options) { _, index ->
                when (index) {
                    0 -> {
                        app.preferences.metricUnits = !app.preferences.metricUnits
                        render(TrackingState.snapshot.value)
                    }
                    1 -> app.preferences.autoPause = !app.preferences.autoPause
                    2 -> requestSensorScan()
                    3 -> selectFitFolder.launch(app.preferences.fitFolderUri)
                    4 -> app.preferences.setAutoPause(
                        app.preferences.activityType,
                        !app.preferences.autoPause(app.preferences.activityType),
                    )
                }
            }
            .show()
    }

    private fun requestSensorScan() {
        val required = listOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
        ).filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (required.isNotEmpty()) {
            pendingBluetooth = true
            permissionLauncher.launch(required.toTypedArray())
        } else {
            scanForSensor()
        }
    }

    private fun scanForSensor() {
        lifecycleScope.launch {
            try {
                app.bleSensors.startScan()
                val progress = AlertDialog.Builder(this@MainActivity)
                    .setTitle(R.string.select_sensor)
                    .setMessage(R.string.scanning_sensors)
                    .setNegativeButton(R.string.cancel) { _, _ -> app.bleSensors.stopScan() }
                    .show()
                delay(SENSOR_SCAN_MILLIS)
                app.bleSensors.stopScan()
                progress.dismiss()
                app.bleSensors.scanError.value?.let { throw IllegalStateException(it) }
                val devices = app.bleSensors.devices.value
                if (devices.isEmpty()) {
                    showToast(getString(R.string.no_sensors_found))
                } else {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(R.string.select_sensor)
                        .setItems(devices.map { "${it.name}\n${it.address}" }.toTypedArray()) { _, index ->
                            app.bleSensors.selectDevice(devices[index].address)
                            showToast(getString(R.string.sensor_connected))
                        }
                        .show()
                }
            } catch (exception: Exception) {
                showToast(exception.message ?: "Bluetooth scan failed")
            }
        }
    }

    private fun sendServiceAction(action: String) {
        val intent = Intent(this, RunTrackingService::class.java).setAction(action)
        ContextCompat.startForegroundService(this, intent)
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun readableUri(uri: Uri?): String? = uri?.lastPathSegment
        ?.substringAfter(':', uri.lastPathSegment ?: "")
        ?.let { "/$it" }

    private companion object {
        const val SENSOR_SCAN_MILLIS = 8_000L
        const val CAPTURE_MAP_UPDATE_MILLIS = 5_000L
    }
}
