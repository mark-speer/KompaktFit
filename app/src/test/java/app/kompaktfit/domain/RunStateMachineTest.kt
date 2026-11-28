package app.kompaktfit.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class RunStateMachineTest {
    @Test
    fun manualPauseAndResumeFollowLegalTransitions() {
        val paused = RunStateMachine.transition(RunState.RUNNING, RunAction.Pause)
        val resumed = RunStateMachine.transition(paused, RunAction.Resume)

        assertEquals(RunState.PAUSED, paused)
        assertEquals(RunState.RUNNING, resumed)
    }

    @Test
    fun autoPauseUsesDistinctStateAndCanAutoResume() {
        val paused = RunStateMachine.transition(RunState.RUNNING, RunAction.AutoPause)
        val resumed = RunStateMachine.transition(paused, RunAction.AutoResume)

        assertEquals(RunState.AUTO_PAUSED, paused)
        assertEquals(RunState.RUNNING, resumed)
    }

    @Test(expected = InvalidRunTransition::class)
    fun invalidTransitionFailsExplicitly() {
        RunStateMachine.transition(RunState.PAUSED, RunAction.AutoPause)
    }
}
