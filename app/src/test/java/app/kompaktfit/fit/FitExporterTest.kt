package app.kompaktfit.fit

import android.content.Context
import app.kompaktfit.data.RunEntity
import app.kompaktfit.data.RunWithPoints
import app.kompaktfit.data.TrackPointEntity
import com.garmin.fit.Decode
import com.garmin.fit.Mesg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import com.garmin.fit.SessionMesg

class FitExporterTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun generatedActivityHasValidFitIntegrityAndExpectedMessages() {
        val output = temporaryFolder.newFile("run.fit")
        val run = RunEntity(
            id = 8,
            startedAtMillis = 1_700_000_000_000,
            finishedAtMillis = 1_700_000_305_000,
            state = "FINISHED",
            activityType = "MOUNTAIN_BIKE",
            elapsedMillis = 305_000,
            movingMillis = 300_000,
            distanceMeters = 1_100.0,
            ascentMeters = 12.0,
            descentMeters = 4.0,
            averageHeartRate = 145,
            maxHeartRate = 155,
            averageCadence = 171,
        )
        val points = listOf(
            point(run.id, 1, 1_700_000_000_000, 0, 0.0, 52.000, -1.000, 140, 170),
            point(run.id, 2, 1_700_000_295_000, 295_000, 1_000.0, 52.008, -1.000, 150, 172),
            point(run.id, 3, 1_700_000_305_000, 305_000, 1_100.0, 52.009, -1.000, 155, 174),
        )

        FitExporter(mock(Context::class.java)).writeFitFile(output, RunWithPoints(run, points))

        assertTrue(output.length() > 14)
        val decoded = Decode()
        var records = 0
        var sessions = 0
        var laps = 0
        var sessionSport = com.garmin.fit.Sport.GENERIC
        var sessionSubSport = com.garmin.fit.SubSport.GENERIC
        val decodedSuccessfully = decoded.read(output.inputStream(), object : com.garmin.fit.MesgListener {
            override fun onMesg(mesg: Mesg) {
                when (mesg.num) {
                    com.garmin.fit.MesgNum.RECORD -> records++
                    com.garmin.fit.MesgNum.SESSION -> {
                        sessions++
                        SessionMesg(mesg).also {
                            sessionSport = it.sport
                            sessionSubSport = it.subSport
                        }
                    }
                    com.garmin.fit.MesgNum.LAP -> laps++
                }
            }
        })
        assertTrue(decodedSuccessfully)
        assertEquals(3, records)
        assertEquals(1, sessions)
        assertEquals(2, laps)
        assertEquals(com.garmin.fit.Sport.CYCLING, sessionSport)
        assertEquals(com.garmin.fit.SubSport.MOUNTAIN, sessionSubSport)

        val restored = FitArchiveReader().read(output.inputStream(), output.name)
        assertNotNull(restored)
        assertEquals(run.startedAtMillis, restored!!.run.startedAtMillis)
        assertEquals("MOUNTAIN_BIKE", restored.run.activityType)
        assertEquals(points.size, restored.points.size)
    }

    private fun point(
        runId: Long,
        sequence: Long,
        timestamp: Long,
        elapsed: Long,
        distance: Double,
        latitude: Double,
        longitude: Double,
        heartRate: Int?,
        cadence: Int?,
    ) = TrackPointEntity(
        runId = runId,
        sequence = sequence,
        timestampMillis = timestamp,
        elapsedMillis = elapsed,
        movingMillis = elapsed.coerceAtMost(300_000),
        latitude = latitude,
        longitude = longitude,
        altitudeMeters = 90.0,
        distanceMeters = distance,
        speedMetersPerSecond = 3.3,
        accuracyMeters = 5f,
        heartRateBpm = heartRate,
        cadenceRpm = cadence,
    )
}
