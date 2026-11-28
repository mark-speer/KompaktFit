package app.kompaktfit.domain

enum class RunState {
    RUNNING,
    PAUSED,
    AUTO_PAUSED,
    FINISHED,
    ;

    val isActive: Boolean
        get() = this == RUNNING || this == PAUSED || this == AUTO_PAUSED
}

sealed interface RunAction {
    data object Start : RunAction
    data object Pause : RunAction
    data object Resume : RunAction
    data object AutoPause : RunAction
    data object AutoResume : RunAction
    data object Finish : RunAction
}

class InvalidRunTransition(message: String) : IllegalStateException(message)

object RunStateMachine {
    fun transition(state: RunState, action: RunAction): RunState = when (action) {
        RunAction.Start -> requireTransition(state, RunState.PAUSED, RunState.RUNNING)
        RunAction.Pause -> requireTransition(state, RunState.RUNNING, RunState.PAUSED)
        RunAction.Resume -> when (state) {
            RunState.PAUSED, RunState.AUTO_PAUSED -> RunState.RUNNING
            else -> throw InvalidRunTransition("Cannot resume from $state")
        }
        RunAction.AutoPause -> requireTransition(state, RunState.RUNNING, RunState.AUTO_PAUSED)
        RunAction.AutoResume -> requireTransition(state, RunState.AUTO_PAUSED, RunState.RUNNING)
        RunAction.Finish -> when (state) {
            RunState.RUNNING, RunState.PAUSED, RunState.AUTO_PAUSED -> RunState.FINISHED
            else -> throw InvalidRunTransition("Cannot finish from $state")
        }
    }

    private fun requireTransition(
        from: RunState,
        expected: RunState,
        to: RunState,
    ): RunState {
        if (from != expected) {
            throw InvalidRunTransition("Cannot transition $expected with state $from")
        }
        return to
    }
}
