package app.kompaktfit.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsReadinessTest {
    @Test
    fun acceptsCurrentAccurateFix() {
        val state = GpsReadiness.evaluate(
            20f,
            "gps",
            1_000,
            2_000,
            6,
            latitude = 47.62,
            longitude = -122.35,
        )
        assertTrue(state.ready)
        assertEquals(47.62, state.latitude!!, 0.0)
        assertEquals(-122.35, state.longitude!!, 0.0)
    }

    @Test
    fun rejectsStaleOrInaccurateFix() {
        assertFalse(
            GpsReadiness.evaluate(20f, "gps", 1_000, 12_000, 6).ready,
        )
        assertFalse(
            GpsReadiness.evaluate(120f, "gps", 2_000, 2_000, 6).ready,
        )
    }
}
