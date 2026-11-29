package app.kompaktfit.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GpsReadinessTest {
    @Test
    fun acceptsCurrentAccurateFix() {
        assertTrue(
            GpsReadiness.evaluate(20f, "gps", 1_000, 2_000, 6).ready,
        )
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
