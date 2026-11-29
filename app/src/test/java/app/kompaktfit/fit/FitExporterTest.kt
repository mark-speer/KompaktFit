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
import com.garmin.fit.FileEncoder
import com.garmin.fit.FileIdMesg
import com.garmin.fit.RecordMesg
import java.util.Date

class FitExporterTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun generatedActivityHasValidFitIntegrityAndExpectedMessages() {
        val output = temporaryFolder.newFile("KompaktFit_run.fit")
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

    @Test
    fun importsLegacyKompaktFitFileWithoutProductName() {
        val output = temporaryFolder.newFile("legacy.fit")
        val encoder = FileEncoder(output)
        encoder.write(
            FileIdMesg().apply {
                setType(com.garmin.fit.File.ACTIVITY)
                setManufacturer(255)
                setProduct(1)
                setTimeCreated(com.garmin.fit.DateTime(Date(1_700_000_000_000)))
            },
        )
        encoder.write(
            SessionMesg().apply {
                setStartTime(com.garmin.fit.DateTime(Date(1_700_000_000_000)))
                setTimestamp(com.garmin.fit.DateTime(Date(1_700_000_060_000)))
                setSport(com.garmin.fit.Sport.RUNNING)
                setSubSport(com.garmin.fit.SubSport.STREET)
                setTotalElapsedTime(60f)
                setTotalTimerTime(60f)
                setTotalDistance(200f)
            },
        )
        encoder.write(
            RecordMesg().apply {
                setTimestamp(com.garmin.fit.DateTime(Date(1_700_000_000_000)))
                setPositionLat((52.0 * SEMICIRCLES_PER_DEGREE).toInt())
                setPositionLong((-1.0 * SEMICIRCLES_PER_DEGREE).toInt())
                setDistance(0f)
            },
        )
        encoder.write(
            RecordMesg().apply {
                setTimestamp(com.garmin.fit.DateTime(Date(1_700_000_060_000)))
                setPositionLat((52.001 * SEMICIRCLES_PER_DEGREE).toInt())
                setPositionLong((-1.001 * SEMICIRCLES_PER_DEGREE).toInt())
                setDistance(200f)
            },
        )
        encoder.close()

        val restored = FitArchiveReader().read(
            output.inputStream(),
            "KompaktFit_2023-11-14_22-13-20.fit",
        )

        assertNotNull(restored)
        assertEquals(200.0, restored!!.run.distanceMeters, 0.1)
        assertEquals(2, restored.points.size)
        assertEquals("ROAD_RUN", restored.run.activityType)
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

    private companion object {
        const val SEMICIRCLES_PER_DEGREE = 11_930_464.711
    }
}
