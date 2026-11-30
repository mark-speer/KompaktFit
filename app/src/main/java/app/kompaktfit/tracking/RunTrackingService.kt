package app.kompaktfit.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.GnssStatus
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.kompaktfit.KompaktFitApplication
import app.kompaktfit.R
import app.kompaktfit.data.RunEntity
import app.kompaktfit.data.TrackPointEntity
import app.kompaktfit.data.ManualLapEntity
import app.kompaktfit.domain.AutoPauseTracker
import app.kompaktfit.domain.ActivityType
import app.kompaktfit.domain.RunAction
import app.kompaktfit.domain.RunMath
import app.kompaktfit.domain.RunState
import app.kompaktfit.domain.RunStateMachine
import app.kompaktfit.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

class RunTrackingService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var autoPause = AutoPauseTracker()
    private val locationManager by lazy { getSystemService(LocationManager::class.java) }
    private val applicationData by lazy { application as KompaktFitApplication }

    private var currentRunId: Long? = null
    private var state: RunState? = null
    private var startedAtMillis = 0L
    private var segmentStartedElapsedRealtime = 0L
    private var elapsedMillis = 0L
    private var movingMillis = 0L
    private var distanceMeters = 0.0
    private var previousLocation: Location? = null
    private var previousAltitude: Double? = null
    private var previousTimestamp: Long = 0L
    private var sequence = 0L
    private var ascentMeters = 0.0
    private var descentMeters = 0.0
    private var timerJob: Job? = null
    private var acceptedGpsPoints = 0
    private var satellitesInUse = 0
    private var currentActivityType = ActivityType.ROAD_RUN

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        observeSensors()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> serviceScope.launch { startRun() }
            ACTION_CONTINUE -> serviceScope.launch { continueRun() }
            ACTION_PAUSE -> serviceScope.launch { pauseRun(false) }
            ACTION_RESUME -> serviceScope.launch { resumeRun(false) }
            ACTION_LAP -> serviceScope.launch { markLap() }
            ACTION_FINISH -> serviceScope.launch { finishRun() }
            ACTION_DISCARD -> serviceScope.launch { discardRun() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopLocationUpdates()
        timerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun startRun() {
        if (currentRunId != null) return
        val active = applicationData.database.runDao().activeRun()
        if (active != null) {
            restoreSnapshot(active)
            acceptedGpsPoints = applicationData.database.runDao().points(active.id).size
            startForegroundTracking()
            applicationData.bleSensors.connectSavedDevice()
            startLocationUpdates()
            publish()
            return
        }
        if (!hasPreciseLocationPermission()) {
            fail("Fine location permission is required")
            stopSelf()
            return
        }
        startedAtMillis = System.currentTimeMillis()
        segmentStartedElapsedRealtime = SystemClock.elapsedRealtime()
        state = RunState.RUNNING
        val activityType = applicationData.preferences.activityType
        currentActivityType = activityType
        autoPause = AutoPauseTracker(
            pauseSpeedMetersPerSecond = activityType.autoPauseSpeedMetersPerSecond,
            resumeSpeedMetersPerSecond = activityType.autoResumeSpeedMetersPerSecond,
        )
        elapsedMillis = 0
        movingMillis = 0
        distanceMeters = 0.0
        ascentMeters = 0.0
        descentMeters = 0.0
        sequence = 0
        previousLocation = null
        previousTimestamp = 0
        previousAltitude = null
        currentRunId = applicationData.database.runDao().insertRun(
            RunEntity(
                startedAtMillis = startedAtMillis,
                state = state!!.name,
                activityType = activityType.name,
            ),
        )
        startForegroundTracking()
        applicationData.bleSensors.connectSavedDevice()
        startLocationUpdates()
        publish()
    }

    private suspend fun continueRun() {
        val run = applicationData.database.runDao().activeRun()
        if (run == null) {
            fail("No interrupted run is available")
            return
        }
        restoreSnapshot(run)
        val activityType = ActivityType.fromStored(run.activityType)
        currentActivityType = activityType
        autoPause = AutoPauseTracker(
            pauseSpeedMetersPerSecond = activityType.autoPauseSpeedMetersPerSecond,
            resumeSpeedMetersPerSecond = activityType.autoResumeSpeedMetersPerSecond,
        )
        sequence = applicationData.database.runDao().points(run.id).maxOfOrNull { it.sequence } ?: 0
        state = RunState.RUNNING
        segmentStartedElapsedRealtime = SystemClock.elapsedRealtime()
        updateRunCheckpoint()
        startForegroundTracking()
        applicationData.bleSensors.connectSavedDevice()
        startLocationUpdates()
        publish()
    }

    private fun restoreSnapshot(run: RunEntity) {
        currentRunId = run.id
        state = run.state.let(RunState::valueOf)
        currentActivityType = ActivityType.fromStored(run.activityType)
        autoPause = AutoPauseTracker(
            pauseSpeedMetersPerSecond = currentActivityType.autoPauseSpeedMetersPerSecond,
            resumeSpeedMetersPerSecond = currentActivityType.autoResumeSpeedMetersPerSecond,
        )
        startedAtMillis = run.startedAtMillis
        elapsedMillis = run.elapsedMillis
        movingMillis = run.movingMillis
        distanceMeters = run.distanceMeters
        ascentMeters = run.ascentMeters
        descentMeters = run.descentMeters
    }

    private suspend fun pauseRun(auto: Boolean) {
        if (state != RunState.RUNNING) return
        updateTimes()
        state = RunStateMachine.transition(
            state!!,
            if (auto) RunAction.AutoPause else RunAction.Pause,
        )
        segmentStartedElapsedRealtime = SystemClock.elapsedRealtime()
        updateRunCheckpoint()
        publish()
    }

    private suspend fun resumeRun(auto: Boolean) {
        if (state != RunState.PAUSED && state != RunState.AUTO_PAUSED) return
        state = RunStateMachine.transition(
            state!!,
            if (auto) RunAction.AutoResume else RunAction.Resume,
        )
        segmentStartedElapsedRealtime = SystemClock.elapsedRealtime()
        autoPause.reset()
        updateRunCheckpoint()
        publish()
    }

    private suspend fun markLap() {
        val runId = currentRunId ?: return
        if (state != RunState.RUNNING) return
        updateTimes()
        val lapIndex = applicationData.database.runDao().manualLaps(runId).size + 1
        applicationData.database.runDao().insertManualLap(
            ManualLapEntity(
                runId = runId,
                lapIndex = lapIndex,
                timestampMillis = System.currentTimeMillis(),
                elapsedMillis = elapsedMillis,
                movingMillis = movingMillis,
                distanceMeters = distanceMeters,
            ),
        )
        publish()
    }

    private suspend fun finishRun() {
        if (state == null || state == RunState.FINISHED) return
        updateTimes()
        state = RunStateMachine.transition(state!!, RunAction.Finish)
        updateRunCheckpoint(finishedAtMillis = System.currentTimeMillis())
        stopLocationUpdates()
        timerJob?.cancel()
        publish()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private suspend fun discardRun() {
        val runId = currentRunId ?: return
        applicationData.database.runDao().run(runId)?.let {
            applicationData.database.runDao().deleteRun(it)
        }
        reset()
        stopLocationUpdates()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates() {
        if (!hasPreciseLocationPermission()) {
            fail("Fine location permission is required")
            return
        }
        val manager = locationManager ?: run {
            fail("Location manager is unavailable")
            return
        }
        if (!manager.isLocationEnabled) {
            fail("Location is disabled on the Kompakt")
            return
        }
        val providers = manager.allProviders
            .filter { manager.isProviderEnabled(it) }
            .filterNot { it == LocationManager.PASSIVE_PROVIDER }
        if (providers.isEmpty()) {
            fail("No enabled location provider is available")
            return
        }
        providers.forEach { provider ->
            manager.requestLocationUpdates(
                provider,
                1_000L,
                0f,
                locationListener,
                mainLooper,
            )
        }
        manager.registerGnssStatusCallback(gnssCallback, android.os.Handler(mainLooper))
        providers
            .mapNotNull(manager::getLastKnownLocation)
            .filter {
                it.hasAccuracy() && it.time >= System.currentTimeMillis() - RECENT_LOCATION_MILLIS
            }
            .minByOrNull { it.accuracy }
            ?.let { lastKnown -> serviceScope.launch { onLocation(lastKnown) } }
        publishStatus("Acquiring via ${providers.joinToString()}", providers.joinToString())
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1_000)
                if (currentRunId != null) {
                    updateTimes()
                    publish()
                    updateRunCheckpoint()
                }
            }
        }
    }

    private fun stopLocationUpdates() {
        if (hasPreciseLocationPermission()) {
            locationManager?.removeUpdates(locationListener)
            locationManager?.unregisterGnssStatusCallback(gnssCallback)
        }
    }

    private val locationListener = LocationListener { location ->
        serviceScope.launch { onLocation(location) }
    }

    private val gnssCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            satellitesInUse = (0 until status.satelliteCount).count { status.usedInFix(it) }
            publish()
        }
    }

    private suspend fun onLocation(location: Location) {
        if (currentRunId == null || !location.hasAccuracy()) return
        if (location.accuracy > MAX_ACCURACY_METERS) {
            publishLocation(
                location,
                "GPS is ${location.accuracy.toInt()} m—waiting for a fix below 80 m",
            )
            return
        }
        if (location.time - previousTimestamp < MIN_SAMPLE_MILLIS) return

        val previous = previousLocation
        var segmentDistance = 0.0
        var calculatedSpeed = location.speed.takeIf { location.hasSpeed() }?.toDouble()
        if (previous != null) {
            val elapsedSeconds = (location.time - previous.time).coerceAtLeast(1) / 1_000.0
            segmentDistance = RunMath.distanceMeters(
                previous.latitude,
                previous.longitude,
                location.latitude,
                location.longitude,
            )
            val measuredSpeed = segmentDistance / elapsedSeconds
            val maxPlausibleSpeed = currentActivityType.maxPlausibleSpeedMetersPerSecond
            if (measuredSpeed > maxPlausibleSpeed) return
            if (calculatedSpeed == null || calculatedSpeed <= 0.0) calculatedSpeed = measuredSpeed
            if (measuredSpeed < MIN_MOVING_SPEED &&
                segmentDistance < MIN_STATIONARY_JITTER_METERS
            ) {
                segmentDistance = 0.0
            }
            if (state == RunState.RUNNING) distanceMeters += segmentDistance
        }

        if (state == RunState.RUNNING) {
            updateTimes()
            val altitude = location.altitude.takeIf { location.hasAltitude() }
            val previousAlt = previousAltitude
            if (altitude != null && previousAlt != null) {
                val delta = altitude - previousAlt
                if (abs(delta) <= MAX_ALTITUDE_DELTA_METERS) {
                    if (delta > 0) ascentMeters += delta else descentMeters += -delta
                }
            }
            previousAltitude = altitude

            if (applicationData.preferences.autoPause(currentActivityType) && calculatedSpeed != null) {
                when (autoPause.sample(calculatedSpeed, false)) {
                    AutoPauseTracker.Action.PAUSE -> {
                        storePoint(location, calculatedSpeed)
                        previousLocation = location
                        previousTimestamp = location.time
                        pauseRun(true)
                        publishLocation(location)
                        return
                    }
                    else -> Unit
                }
            }
            storePoint(location, calculatedSpeed)
            previousLocation = location
            previousTimestamp = location.time
        } else if (state == RunState.AUTO_PAUSED && calculatedSpeed != null) {
            when (autoPause.sample(calculatedSpeed, true)) {
                AutoPauseTracker.Action.RESUME -> {
                    resumeRun(true)
                    distanceMeters += segmentDistance
                    storePoint(location, calculatedSpeed)
                }
                else -> Unit
            }
            previousLocation = location
            previousTimestamp = location.time
        } else {
            previousLocation = location
            previousTimestamp = location.time
        }
        publishLocation(location)
    }

    private suspend fun storePoint(location: Location, speed: Double?) {
        val runId = currentRunId ?: return
        sequence++
        val sensors = currentSensors()
        applicationData.database.runDao().insertPoint(
            TrackPointEntity(
                runId = runId,
                sequence = sequence,
                timestampMillis = location.time,
                elapsedMillis = elapsedMillis,
                movingMillis = movingMillis,
                latitude = location.latitude,
                longitude = location.longitude,
                altitudeMeters = location.altitude.takeIf { location.hasAltitude() },
                distanceMeters = distanceMeters,
                speedMetersPerSecond = speed,
                accuracyMeters = location.accuracy,
                heartRateBpm = sensors.heartRateBpm,
                cadenceRpm = sensors.cadenceRpm,
            ),
        )
        acceptedGpsPoints++
    }

    private fun observeSensors() {
        serviceScope.launch {
            applicationData.bleSensors.reading.collect { publish() }
        }
    }

    private fun currentSensors(): SensorValues {
        val reading = applicationData.bleSensors.reading.value
        val isFresh = System.currentTimeMillis() - reading.receivedAtMillis <= SENSOR_STALE_MILLIS
        return SensorValues(
            heartRateBpm = reading.heartRateBpm.takeIf { isFresh },
            cadenceRpm = reading.cadenceRpm.takeIf { isFresh },
        )
    }

    private suspend fun updateRunCheckpoint(finishedAtMillis: Long? = null) {
        val runId = currentRunId ?: return
        val existing = applicationData.database.runDao().run(runId) ?: return
        applicationData.database.runDao().updateRun(
            existing.copy(
                finishedAtMillis = finishedAtMillis,
                state = state?.name ?: existing.state,
                elapsedMillis = elapsedMillis,
                movingMillis = movingMillis,
                distanceMeters = distanceMeters,
                ascentMeters = ascentMeters,
                descentMeters = descentMeters,
            ),
        )
        if (finishedAtMillis != null) {
            val finished = applicationData.database.runDao().run(runId) ?: return
            val points = applicationData.database.runDao().points(runId)
            applicationData.database.runDao().updateRun(
                finished.copy(
                    averageHeartRate = points.mapNotNull { it.heartRateBpm }.average()
                        .takeIf { it.isFinite() }?.toInt(),
                    maxHeartRate = points.mapNotNull { it.heartRateBpm }.maxOrNull(),
                    averageCadence = points.mapNotNull { it.cadenceRpm }.average()
                        .takeIf { it.isFinite() }?.toInt(),
                ),
            )
        }
    }

    private fun updateTimes() {
        if (segmentStartedElapsedRealtime == 0L) return
        val now = SystemClock.elapsedRealtime()
        val added = now - segmentStartedElapsedRealtime
        elapsedMillis += added
        if (state == RunState.RUNNING) movingMillis += added
        segmentStartedElapsedRealtime = now
    }

    private fun publishLocation(location: Location, gpsStatusMessage: String? = null) {
        val sensors = currentSensors()
        TrackingState.update(
            TrackingSnapshot(
                runId = currentRunId,
                state = state,
                elapsedMillis = elapsedMillis,
                movingMillis = movingMillis,
                distanceMeters = distanceMeters,
                latitude = location.latitude,
                longitude = location.longitude,
                currentSpeedMetersPerSecond = location.speed.takeIf { location.hasSpeed() }?.toDouble(),
                accuracyMeters = location.accuracy.takeIf { location.hasAccuracy() },
                acceptedPoints = acceptedGpsPoints,
                gpsStatusMessage = gpsStatusMessage,
                provider = location.provider,
                satellitesInUse = satellitesInUse,
                heartRateBpm = sensors.heartRateBpm,
                cadenceRpm = sensors.cadenceRpm,
            ),
        )
    }

    private fun publish() {
        val current = TrackingState.snapshot.value
        val sensors = currentSensors()
        TrackingState.update(
            TrackingSnapshot(
                runId = currentRunId,
                state = state,
                elapsedMillis = elapsedMillis,
                movingMillis = movingMillis,
                distanceMeters = distanceMeters,
                latitude = current.latitude,
                longitude = current.longitude,
                currentSpeedMetersPerSecond = current.currentSpeedMetersPerSecond,
                accuracyMeters = current.accuracyMeters,
                acceptedPoints = acceptedGpsPoints,
                gpsStatusMessage = current.gpsStatusMessage,
                provider = current.provider,
                satellitesInUse = satellitesInUse,
                heartRateBpm = sensors.heartRateBpm,
                cadenceRpm = sensors.cadenceRpm,
            ),
        )
    }

    private fun fail(message: String) {
        TrackingState.update(TrackingState.snapshot.value.copy(error = message))
    }

    private fun publishStatus(message: String, provider: String? = null) {
        TrackingState.update(
            TrackingState.snapshot.value.copy(
                runId = currentRunId,
                state = state,
                gpsStatusMessage = message,
                provider = provider,
                satellitesInUse = satellitesInUse,
            ),
        )
    }

    private fun reset() {
        currentRunId = null
        state = null
        startedAtMillis = 0
        elapsedMillis = 0
        movingMillis = 0
        distanceMeters = 0.0
        previousLocation = null
        previousTimestamp = 0
        sequence = 0
        acceptedGpsPoints = 0
        satellitesInUse = 0
        currentActivityType = ActivityType.ROAD_RUN
        TrackingState.update(TrackingSnapshot())
    }

    private fun startForegroundTracking() {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.recording_notification))
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
        startForeground(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.tracking_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.tracking_channel_description)
        }
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun hasPreciseLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private data class SensorValues(
        val heartRateBpm: Int?,
        val cadenceRpm: Int?,
    )

    companion object {
        const val ACTION_START = "app.kompaktfit.action.START"
        const val ACTION_CONTINUE = "app.kompaktfit.action.CONTINUE"
        const val ACTION_PAUSE = "app.kompaktfit.action.PAUSE"
        const val ACTION_RESUME = "app.kompaktfit.action.RESUME"
        const val ACTION_LAP = "app.kompaktfit.action.LAP"
        const val ACTION_FINISH = "app.kompaktfit.action.FINISH"
        const val ACTION_DISCARD = "app.kompaktfit.action.DISCARD"
        private const val CHANNEL_ID = "run_tracking"
        private const val NOTIFICATION_ID = 4101
        private const val MAX_ACCURACY_METERS = 80f
        private const val MIN_MOVING_SPEED = 0.5
        private const val MIN_STATIONARY_JITTER_METERS = 8.0
        private const val MAX_ALTITUDE_DELTA_METERS = 30.0
        private const val MIN_SAMPLE_MILLIS = 700L
        private const val SENSOR_STALE_MILLIS = 15_000L
        private const val RECENT_LOCATION_MILLIS = 5 * 60_000L
    }
}
