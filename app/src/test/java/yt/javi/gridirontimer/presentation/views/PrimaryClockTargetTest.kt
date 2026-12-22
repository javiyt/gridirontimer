package yt.javi.gridirontimer.presentation.views

import org.junit.Assert.assertEquals
import org.junit.Test
import yt.javi.gridirontimer.presentation.viewmodel.TimerState

class PrimaryClockTargetTest {

    private fun target(
        inHalftime: Boolean = false,
        halftimePending: Boolean = false,
        timeoutState: TimerState = TimerState.Idle,
        gameClockState: TimerState = TimerState.Idle,
        playPrimary: Boolean = false,
        activePlayClockState: TimerState = TimerState.Idle
    ) = resolvePrimaryClockTarget(
        inHalftime,
        halftimePending,
        timeoutState,
        gameClockState,
        playPrimary,
        activePlayClockState
    )

    @Test
    fun `a running game clock is the primary target`() {
        assertEquals(PrimaryClockTarget.GAME, target(gameClockState = TimerState.Running))
        assertEquals(PrimaryClockTarget.GAME, target(gameClockState = TimerState.Paused))
        assertEquals(PrimaryClockTarget.GAME, target(gameClockState = TimerState.Idle))
    }

    @Test
    fun `a finished game clock with nothing else active has no target`() {
        assertEquals(PrimaryClockTarget.NONE, target(gameClockState = TimerState.Finished))
    }

    @Test
    fun `a showing timeout clock wins over the game clock`() {
        assertEquals(
            PrimaryClockTarget.TIMEOUT,
            target(
                timeoutState = TimerState.Running,
                gameClockState = TimerState.Paused
            )
        )
        assertEquals(
            PrimaryClockTarget.TIMEOUT,
            target(
                timeoutState = TimerState.Paused,
                gameClockState = TimerState.Idle
            )
        )
    }

    @Test
    fun `a showing timeout clock wins over a play-clock primary layout`() {
        assertEquals(
            PrimaryClockTarget.TIMEOUT,
            target(
                timeoutState = TimerState.Running,
                playPrimary = true,
                activePlayClockState = TimerState.Running
            )
        )
    }

    @Test
    fun `a running break clock is the target`() {
        assertEquals(
            PrimaryClockTarget.HALFTIME,
            target(inHalftime = true, gameClockState = TimerState.Finished)
        )
        assertEquals(
            PrimaryClockTarget.HALFTIME,
            target(inHalftime = true, timeoutState = TimerState.Running)
        )
    }

    @Test
    fun `a pending break is the target so the button can start it`() {
        assertEquals(
            PrimaryClockTarget.HALFTIME,
            target(halftimePending = true, gameClockState = TimerState.Finished)
        )
        assertEquals(
            PrimaryClockTarget.HALFTIME,
            target(halftimePending = true, playPrimary = true)
        )
    }

    @Test
    fun `a play-clock primary layout targets the play clock even while the game clock runs`() {
        assertEquals(
            PrimaryClockTarget.PLAY,
            target(playPrimary = true, gameClockState = TimerState.Running)
        )
        assertEquals(
            PrimaryClockTarget.PLAY,
            target(playPrimary = true, gameClockState = TimerState.Idle)
        )
        assertEquals(
            PrimaryClockTarget.PLAY,
            target(playPrimary = true, gameClockState = TimerState.Finished)
        )
    }

    @Test
    fun `a game-primary layout never targets the play clock`() {
        assertEquals(
            PrimaryClockTarget.GAME,
            target(
                playPrimary = false,
                gameClockState = TimerState.Running,
                activePlayClockState = TimerState.Running
            )
        )
    }
}