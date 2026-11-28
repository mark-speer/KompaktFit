package app.kompaktfit.domain

class AutoPauseTracker(
    private val pauseSpeedMetersPerSecond: Double = 0.55,
    private val resumeSpeedMetersPerSecond: Double = 1.0,
    private val pauseSamples: Int = 4,
    private val resumeSamples: Int = 3,
) {
    private var lowSpeedSamples = 0
    private var movingSamples = 0

    fun sample(speedMetersPerSecond: Double, currentlyPaused: Boolean): Action {
        return if (currentlyPaused) {
            if (speedMetersPerSecond >= resumeSpeedMetersPerSecond) {
                movingSamples++
                lowSpeedSamples = 0
                if (movingSamples >= resumeSamples) {
                    movingSamples = 0
                    Action.RESUME
                } else {
                    Action.NONE
                }
            } else {
                movingSamples = 0
                Action.NONE
            }
        } else {
            if (speedMetersPerSecond < pauseSpeedMetersPerSecond) {
                lowSpeedSamples++
                movingSamples = 0
                if (lowSpeedSamples >= pauseSamples) {
                    lowSpeedSamples = 0
                    Action.PAUSE
                } else {
                    Action.NONE
                }
            } else {
                lowSpeedSamples = 0
                Action.NONE
            }
        }
    }

    fun reset() {
        lowSpeedSamples = 0
        movingSamples = 0
    }

    enum class Action {
        NONE,
        PAUSE,
        RESUME,
    }
}
