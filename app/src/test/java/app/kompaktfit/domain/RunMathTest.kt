package app.kompaktfit.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunMathTest {
    @Test
    fun distanceBetweenKnownLondonPointsIsAboutOneKilometer() {
        val distance = RunMath.distanceMeters(51.5074, -0.1278, 51.5163, -0.1278)

        assertTrue(distance in 985.0..995.0)
    }

    @Test
    fun paceAndDurationFormatsUseMovingTime() {
        assertEquals(300.0, RunMath.paceSecondsPerKilometer(1_000.0, 300_000)!!, 0.001)
        assertEquals("5:00", RunMath.formatPace(300.0))
        assertEquals("1:02:03", RunMath.formatDuration(3_723_000))
    }

    @Test
    fun missingDistanceDoesNotInventPace() {
        assertEquals(null, RunMath.paceSecondsPerKilometer(0.0, 60_000))
    }
}
