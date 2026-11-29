package app.kompaktfit.backup

import android.content.Context
import app.kompaktfit.data.AppDatabase
import app.kompaktfit.data.BackupSettings
import app.kompaktfit.data.RunEntity
import app.kompaktfit.data.TrackPointEntity
import org.junit.Test
import org.mockito.Mockito.mock

class PortableBackupValidationTest {
    private val backup = PortableBackup(
        mock(Context::class.java),
        mock(AppDatabase::class.java),
    )

    @Test
    fun acceptsCompleteVersionOneBackup() {
        backup.validate(
            BackupManifest(
                createdAtMillis = 1_000,
                activityCount = 1,
                pointCount = 1,
                lapCount = 0,
            ),
            history(),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongPointCount() {
        backup.validate(
            BackupManifest(
                createdAtMillis = 1_000,
                activityCount = 1,
                pointCount = 2,
                lapCount = 0,
            ),
            history(),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnfinishedActivity() {
        val content = history()
        val invalid = content.activities.first().copy(
            run = content.activities.first().run.copy(state = "RUNNING"),
        )
        backup.validate(
            BackupManifest(
                createdAtMillis = 1_000,
                activityCount = 1,
                pointCount = 1,
                lapCount = 0,
            ),
            content.copy(activities = listOf(invalid)),
        )
    }

    private fun history() = BackupHistory(
        activities = listOf(
            ActivityBackup(
                run = RunEntity(
                    id = 1,
                    startedAtMillis = 1_000,
                    finishedAtMillis = 2_000,
                    state = "FINISHED",
                ),
                points = listOf(
                    TrackPointEntity(
                        runId = 1,
                        sequence = 1,
                        timestampMillis = 1_500,
                        elapsedMillis = 500,
                        movingMillis = 500,
                        latitude = 52.0,
                        longitude = -1.0,
                        altitudeMeters = null,
                        distanceMeters = 10.0,
                        speedMetersPerSecond = 2.0,
                        accuracyMeters = 5f,
                        heartRateBpm = null,
                        cadenceRpm = null,
                    ),
                ),
                laps = emptyList(),
            ),
        ),
        settings = BackupSettings(
            metricUnits = true,
            autoPause = true,
            activityType = "ROAD_RUN",
            heartRateDeviceAddress = null,
        ),
    )
}
