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
    fun gameExpiryWaitsForOtherClocksAndDoesNotResurrect() {
        val store = load()
        store.begin(5_000, false)
        val match = checkNotNull(store.current)
        match.game.startTimer(match.duration)
        match.play.startTimer(25_000)
        scheduler.elapsed = 6_000
        val recovered = load()
        assertEquals(TimerState.Finished, recovered.current?.game?.state?.value)
        assertEquals(19_000L, recovered.current?.play?.time?.value)
        scheduler.latest().finish()
        assertNull(recovered.current)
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
        assertNull(load(2).current)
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
