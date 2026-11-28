package app.kompaktfit.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoPauseTrackerTest {
    @Test
    fun severalLowSpeedSamplesAreNeededBeforePause() {
        val tracker = AutoPauseTracker()

        assertEquals(AutoPauseTracker.Action.NONE, tracker.sample(0.2, false))
        assertEquals(AutoPauseTracker.Action.NONE, tracker.sample(0.2, false))
        assertEquals(AutoPauseTracker.Action.NONE, tracker.sample(0.2, false))
        assertEquals(AutoPauseTracker.Action.PAUSE, tracker.sample(0.2, false))
    }

    @Test
    fun movingHysteresisPreventsImmediateResume() {
        val tracker = AutoPauseTracker()

        assertEquals(AutoPauseTracker.Action.NONE, tracker.sample(1.1, true))
        assertEquals(AutoPauseTracker.Action.NONE, tracker.sample(1.1, true))
        assertEquals(AutoPauseTracker.Action.RESUME, tracker.sample(1.1, true))
    }
}
