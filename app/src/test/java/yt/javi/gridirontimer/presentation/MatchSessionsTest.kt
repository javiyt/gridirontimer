package yt.javi.gridirontimer.presentation

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import yt.javi.gridirontimer.presentation.viewmodel.FakeCountdownScheduler
import yt.javi.gridirontimer.presentation.viewmodel.TimerState

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MatchSessionsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val scheduler = FakeCountdownScheduler()
    private var wall = 1_000_000L
    private fun load(boot: Int = 1) = MatchSessions(context, scheduler, boot) { wall }

    @Test
    fun runningClocksRecoverFromDeadlinesWithoutTicksOrWallClockDrift() {
        val store = load()
        store.begin(720_000, false)
        val match = checkNotNull(store.current)
        match.game.startTimer(match.duration)
        scheduler.elapsed = 3_540L
        match.play.startTimer(40_000)
        scheduler.elapsed += 2_010
        wall += 3_600_000
        val restored = checkNotNull(load().current)
        assertFalse(restored.flag)
        assertEquals(720_000L, restored.duration)
        assertEquals(714_450L, restored.game.time.value)
        assertEquals(37_990L, restored.play.time.value)
        assertEquals(40_000L, restored.play.presetDuration.value)
        assertTrue(restored.running)
        assertEquals(TimerState.Idle, restored.seven.state.value)
    }

    @Test
    fun pausedMatchAndTimeoutStayFrozenUntilExplicitResume() {
        val store = load()
        store.begin(900_000, true)
        val match = checkNotNull(store.current)
        match.game.startTimer(match.duration)
        scheduler.elapsed = 12_345
        match.game.pauseTimer()
        match.timeout.startTimer()
        scheduler.elapsed += 9_543
        match.timeout.pauseTimer()
        scheduler.elapsed += 600_000
        val recovered = load()
        recovered.begin(720_000, false)
        val restored = checkNotNull(recovered.current)
        assertTrue(restored.flag)
        assertFalse(restored.running)
        assertEquals(TimerState.Paused, restored.game.state.value)
        assertEquals(887_655L, restored.game.time.value)
        assertEquals(TimerState.Paused, restored.timeout.state.value)
        restored.timeout.resumeTimer()
        assertEquals(50_457L, scheduler.latest().remainingMs)
        recovered.end()
        assertTrue(scheduler.latest().canceled)
        assertNull(load().current)
    }

    @Test
    fun sevenSecondClockExpiresWithoutRestartingOrEndingMatch() {
        val store = load()
        store.begin(1_200_000, true)
        val match = checkNotNull(store.current)
        match.seven.startTimer(7_000)
        scheduler.elapsed = 1_500
        assertEquals(5_500L, load().current?.seven?.time?.value)
        scheduler.elapsed = 7_001
        val restored = checkNotNull(load().current)
        assertEquals(TimerState.Finished, restored.seven.state.value)
        assertFalse(restored.running)
        assertEquals(TimerState.Idle, restored.game.state.value)
    }

    @Test
    fun gameExpiryRollsIntoNextQuarterWithoutResurrectingOrEndingMatch() {
        val store = load()
        store.begin(5_000, false)
        val match = checkNotNull(store.current)
        match.game.startTimer(match.duration)
        match.play.startTimer(25_000)
        scheduler.elapsed = 6_000
        val recovered = load()
        val m = checkNotNull(recovered.current)
        // The 1st quarter expired and rolled into the 2nd: the game clock is rearmed
        // (Idle), not resurrected, and the open match is not ended by the expiry.
        assertEquals(4, m.periodCount)
        assertEquals(2, m.period.value)
        assertEquals(TimerState.Idle, m.game.state.value)
        assertEquals(5_000L, m.game.time.value)
        assertEquals(19_000L, m.play.time.value)
        assertFalse(m.complete)
    }

    @Test
    fun matchCompletesOnlyAfterFinalHalfFollowingHalftime() {
        val store = load()
        store.begin(5_000, true)
        val match = checkNotNull(store.current)
        assertEquals(1, match.period.value)
        match.game.startTimer(match.duration)
        scheduler.latest().finish()
        // 1st half over -> halftime opens automatically, the period is unchanged.
        assertEquals(1, match.period.value)
        assertTrue(match.inHalftime)
        scheduler.latest().finish()
        // Halftime over -> the 2nd half is armed and waiting, not yet running.
        assertEquals(2, match.period.value)
        assertEquals(TimerState.Idle, match.game.state.value)
        assertFalse(match.inHalftime)
        match.game.startTimer(match.duration)
        scheduler.latest().finish()
        // Final half over -> the match completes and is cleaned up.
        assertNull(store.current)
        assertNull(load().current)
    }

    @Test
    fun rebootUsesWallTimeOnlyOnceAndNeverExtendsAClock() {
        scheduler.elapsed = 94_000
        val store = load()
        store.begin(60_000, true)
        store.current!!.game.startTimer(60_000)
        scheduler.elapsed = 2_000
        wall += 15_000
        assertEquals(45_000L, load(2).current?.game?.time?.value)
        wall += 500_000
        scheduler.elapsed += 5_000
        assertEquals(40_000L, load(2).current?.game?.time?.value)
        scheduler.elapsed += 40_000
        val afterRebootExpiry = load(2)
        // The 1st half expired after the reboot recovery; it rolls into halftime, so the
        // match is still open. The wall-clock offset never extended or resurrected it.
        assertEquals(1, afterRebootExpiry.current?.period?.value)
        assertTrue(checkNotNull(afterRebootExpiry.current).inHalftime)
    }

    @Test
    fun warningsDoNotNeedAComposedScreen() {
        val store = load()
        store.begin(1_200_000, true)
        val match = checkNotNull(store.current)
        val pulses = mutableListOf<Int>()
        match.alerts { pulses.add(it) }
        match.game.startTimer(match.duration)
        scheduler.latest().emitTick(120_000L)
        scheduler.latest().emitTick(9_000L)
        match.play.startTimer(25_000)
        scheduler.latest().emitTick(10_000L)
        match.seven.startTimer(7_000)
        scheduler.latest().finish()
        match.timeout.startTimer()
        scheduler.latest().emitTick(5_000L)
        scheduler.latest().finish()
        assertEquals(listOf(5, 1, 1, 3, 2, 3), pulses)
    }
}
