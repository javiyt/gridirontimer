package yt.javi.gridirontimer.presentation.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchdownControllerTest {
    private val scheduler = FakeCountdownScheduler()

    private class Fixture(
        val controller: TouchdownController,
        val history: MatchHistoryRepository,
        val matchId: String,
        val game: TimerViewModel,
        val period: MutableStateFlow<Int>,
    )

    private fun fixture(
        mode: MatchMode = MatchMode.TACKLE,
        period: Int = 1,
        gameDurationMs: Long = 120_000L,
        twoMinuteWarningStartMs: Long = 120_000L,
        wallTime: () -> Long = { 5_000L },
    ): Fixture {
        val history = MatchHistoryRepository(InMemoryMatchHistoryStore())
        val record = history.createMatch(mode, if (mode == MatchMode.FLAG) 2 else 4, 0L)
        val game = TimerViewModel(scheduler).apply { startTimer(gameDurationMs) }
        val periodFlow = MutableStateFlow(period)
        val controller = TouchdownController(
            history, record.id, mode, twoMinuteWarningStartMs, game, periodFlow, scheduler,
            wallTime
        )
        return Fixture(controller, history, record.id, game, periodFlow)
    }

    /** Records a confirmed touchdown for HOME wearing jersey 8 and returns the stored event. */
    private fun Fixture.scoreTouchdown(): MatchEvent {
        val event = controller.recordTouchdown()
        assertTrue(controller.confirm(TimeoutTeam.HOME, 8))
        return event
    }

    @Test
    fun `recordTouchdown captures the clock and period at the tap, opens a pending draft and pauses for tackle`() {
        val f = fixture()
        scheduler.elapsed = 2_000L // no tick emitted, so the rendered time is stale

        val event = f.controller.recordTouchdown()

        // Captured from the deadline, not the stale rendered 120_000.
        assertEquals(118_000L, event.gameClockMs)
        assertEquals(1, event.period)
        assertTrue(event.clockRunning)
        assertEquals(5_000L, event.capturedAtMs)
        assertEquals(MatchEventStatus.PENDING, event.status)
        assertEquals(MatchEventKind.TOUCHDOWN, event.kind)

        // Tackle always pauses the game clock on a touchdown.
        assertEquals(TimerState.Paused, f.game.state.value)
        assertEquals(1, f.controller.revision)
        assertNotNull(f.controller.openTouchdown())
    }

    @Test
    fun `a repeated tap returns the same draft and never duplicates the score`() {
        val f = fixture()

        val first = f.controller.recordTouchdown()
        val second = f.controller.recordTouchdown()

        assertEquals(first.id, second.id)
        assertEquals(first.capturedAtMs, second.capturedAtMs)
        assertEquals(1, f.history.eventsFor(f.matchId).size)
        assertEquals(1, f.controller.revision) // the repeat tap did not bump it again
    }

    @Test
    fun `confirm preserves the captured instant, period and sequence and adds six points once`() {
        val f = fixture()
        val event = f.controller.recordTouchdown()

        assertTrue(f.controller.confirm(TimeoutTeam.HOME, 0)) // jersey 0 is a valid value

        val stored = f.history.eventsFor(f.matchId).single()
        assertEquals(MatchEventStatus.CONFIRMED, stored.status)
        assertEquals("home", stored.values[EVENT_VALUE_TEAM])
        assertEquals("0", stored.values[TouchdownRules.EVENT_VALUE_JERSEY])
        // The original captured instant, period and sequence are preserved.
        assertEquals(event.period, stored.period)
        assertEquals(event.gameClockMs, stored.gameClockMs)
        assertEquals(event.capturedAtMs, stored.capturedAtMs)
        assertEquals(event.sequence, stored.sequence)
        assertEquals(2, f.controller.revision)
        assertNull(f.controller.openTouchdown())

        assertEquals(6, f.controller.scoreFor(TimeoutTeam.HOME))
        assertEquals(0, f.controller.scoreFor(TimeoutTeam.AWAY))
    }

    @Test
    fun `cancel closes the draft and adds no points`() {
        val f = fixture()
        f.controller.recordTouchdown()

        f.controller.cancel()

        assertEquals(MatchEventStatus.VOIDED, f.history.eventsFor(f.matchId).single().status)
        assertNull(f.controller.openTouchdown())
        assertEquals(0, f.controller.scoreFor(TimeoutTeam.HOME))
        assertEquals(0, f.controller.scoreFor(TimeoutTeam.AWAY))
        assertEquals(2, f.controller.revision)
    }

    @Test
    fun `confirm and cancel are no-ops when no draft is open`() {
        val f = fixture()
        assertFalse(f.controller.confirm(TimeoutTeam.HOME, 1))
        f.controller.cancel() // must not throw
        assertEquals(0, f.history.eventsFor(f.matchId).size)
    }

    @Test
    fun `each confirmed touchdown adds six points exactly once`() {
        val f = fixture()
        f.controller.recordTouchdown()
        f.controller.confirm(TimeoutTeam.HOME, 8)
        assertEquals(6, f.controller.scoreFor(TimeoutTeam.HOME))

        f.controller.recordTouchdown()
        f.controller.confirm(TimeoutTeam.HOME, 8)
        assertEquals(12, f.controller.scoreFor(TimeoutTeam.HOME))
        assertEquals(2, f.history.countedEvents(f.matchId).size)
    }

    @Test
    fun `tackle never restarts an already paused clock`() {
        val f = fixture()
        f.game.pauseTimer() // the official had paused the clock before the score
        assertEquals(TimerState.Paused, f.game.state.value)

        val event = f.controller.recordTouchdown()

        assertFalse(event.clockRunning)
        // The clock stays paused; the touchdown never restarts it.
        assertEquals(TimerState.Paused, f.game.state.value)
    }

    @Test
    fun `flag keeps the clock running above the two-minute threshold`() {
        // An 8:00 half with a 2:00 threshold: a touchdown at 8:00 leaves the clock running.
        val f = fixture(mode = MatchMode.FLAG, gameDurationMs = 480_000L)

        val event = f.controller.recordTouchdown()

        assertTrue(event.clockRunning)
        assertEquals(480_000L, event.gameClockMs)
        assertEquals(TimerState.Running, f.game.state.value)
    }

    @Test
    fun `flag pauses the clock at or below the two-minute threshold`() {
        val f = fixture(mode = MatchMode.FLAG, gameDurationMs = 480_000L)
        scheduler.elapsed = 390_000L // 01:30 left -> at/below the 02:00 threshold

        val event = f.controller.recordTouchdown()

        assertTrue(event.clockRunning) // captured as running at the instant of the tap
        assertEquals(90_000L, event.gameClockMs)
        // The policy paused it from the captured snapshot.
        assertEquals(TimerState.Paused, f.game.state.value)
    }

    @Test
    fun `a touchdown on the last play keeps its original period and instant after confirmation`() {
        val f = fixture(mode = MatchMode.FLAG, period = 2, gameDurationMs = 480_000L)
        f.controller.recordTouchdown() // captured running at 8:00 in the second half

        // The clock runs out and the period moves before the official confirms; the draft must not.
        scheduler.elapsed = 480_000L
        f.period.value = 1

        assertTrue(f.controller.confirm(TimeoutTeam.HOME, 8))

        val stored = f.history.eventsFor(f.matchId).single()
        assertEquals(2, stored.period) // the original period, not the changed one
        assertEquals(480_000L, stored.gameClockMs) // the tap-time clock, not 00:00
        assertEquals(5_000L, stored.capturedAtMs)
    }

    @Test
    fun `pendingTryTarget exposes the most recent confirmed touchdown`() {
        val f = fixture()
        assertNull(f.controller.pendingTryTarget())

        val first = f.controller.recordTouchdown()
        f.controller.confirm(TimeoutTeam.HOME, 8)
        assertEquals(first.id, f.controller.pendingTryTarget()?.id)

        val second = f.controller.recordTouchdown()
        f.controller.confirm(TimeoutTeam.AWAY, 21)
        assertEquals(second.id, f.controller.pendingTryTarget()?.id) // highest sequence
    }

    // ---- try outcomes (#86) ----

    @Test
    fun `a +1 try links to the touchdown, carries its team and scores seven`() {
        val f = fixture()
        val td = f.scoreTouchdown()
        assertNotNull(f.controller.pendingTryTarget())

        val tryEvent = f.controller.recordTry(TryOutcome.ONE)

        assertNotNull(tryEvent)
        assertEquals(MatchEventKind.TRY, tryEvent!!.kind)
        assertEquals(MatchEventStatus.CONFIRMED, tryEvent.status)
        assertEquals(td.id, tryEvent.referenceEventId) // linked to the touchdown by id
        assertEquals(TimeoutTeam.HOME.settingValue, tryEvent.values[EVENT_VALUE_TEAM])
        assertEquals(TryOutcome.ONE.settingValue, tryEvent.values[EVENT_VALUE_TRY_OUTCOME])
        // The try never inherits the touchdown scorer.
        assertNull(tryEvent.values[TouchdownRules.EVENT_VALUE_JERSEY])
        assertEquals(7, f.controller.scoreFor(TimeoutTeam.HOME))
        // The sequence is resolved: the TD control target returns and a new TD can be recorded.
        assertNull(f.controller.pendingTryTarget())
        val next = f.controller.recordTouchdown()
        assertEquals(td.sequence + 2, next.sequence)
    }

    @Test
    fun `a +2 try scores eight`() {
        val f = fixture()
        f.scoreTouchdown()

        f.controller.recordTry(TryOutcome.TWO)

        assertEquals(8, f.controller.scoreFor(TimeoutTeam.HOME))
        assertEquals(0, f.controller.scoreFor(TimeoutTeam.AWAY))
    }

    @Test
    fun `a missed try adds nothing and stays visible in the history`() {
        val f = fixture()
        val td = f.scoreTouchdown()

        val missed = f.controller.recordTry(TryOutcome.MISS)

        assertNotNull(missed)
        assertEquals(TryOutcome.MISS.settingValue, missed!!.values[EVENT_VALUE_TRY_OUTCOME])
        assertEquals(MatchEventStatus.CONFIRMED, missed.status) // counted, so it stays visible
        assertEquals(6, f.controller.scoreFor(TimeoutTeam.HOME))
        assertTrue(f.history.eventsFor(f.matchId).any { it.id == missed.id })
        assertNull(f.controller.pendingTryTarget())
    }

    @Test
    fun `closing a sequence without an attempt is not counted as a miss`() {
        val f = fixture()
        f.scoreTouchdown()

        val closed = f.controller.recordTry(TryOutcome.NONE)

        assertNotNull(closed)
        assertEquals(TryOutcome.NONE.settingValue, closed!!.values[EVENT_VALUE_TRY_OUTCOME])
        assertEquals(6, f.controller.scoreFor(TimeoutTeam.HOME))
        // The no-attempt outcome is distinct from a miss and resolves the sequence once.
        assertNotEquals(
            TryOutcome.MISS.settingValue,
            closed.values[EVENT_VALUE_TRY_OUTCOME]
        )
        assertNull(f.controller.pendingTryTarget())
        assertNull(f.controller.recordTry(TryOutcome.ONE)) // the sequence stays closed
    }

    @Test
    fun `a flag try carries its own game time while the clock keeps running`() {
        // An 8:00 half: a TD at 07:10 above the 02:00 threshold leaves the clock running (#85),
        // and a +2 at 06:53 captures its own game time (#86).
        val f = fixture(mode = MatchMode.FLAG, gameDurationMs = 480_000L)
        scheduler.elapsed = 50_000L
        val td = f.scoreTouchdown()
        assertEquals(430_000L, td.gameClockMs) // 07:10
        assertEquals(TimerState.Running, f.game.state.value)

        scheduler.elapsed = 67_000L
        val tryEvent = f.controller.recordTry(TryOutcome.TWO)!!

        assertEquals(413_000L, tryEvent.gameClockMs) // 06:53, its own game time
        assertEquals(1, tryEvent.period)
        assertTrue(tryEvent.clockRunning)
        assertEquals(td.id, tryEvent.referenceEventId)
        assertEquals(td.sequence + 1, tryEvent.sequence) // two linked, ordered events
        assertEquals(8, f.controller.scoreFor(TimeoutTeam.HOME))
    }

    @Test
    fun `a tackle try on the paused clock shares the displayed time but keeps its own instant and sequence`() {
        var wall = 5_000L
        val f = fixture(wallTime = { wall })
        val td = f.scoreTouchdown() // tackle paused the clock at the TD instant
        assertEquals(TimerState.Paused, f.game.state.value)

        wall = 9_000L // seconds later, the official taps the outcome
        val tryEvent = f.controller.recordTry(TryOutcome.TWO)!!

        assertEquals(td.gameClockMs, tryEvent.gameClockMs) // same displayed time
        assertEquals(9_000L, tryEvent.capturedAtMs) // its own tap instant
        assertTrue(tryEvent.capturedAtMs > td.capturedAtMs)
        assertEquals(td.sequence + 1, tryEvent.sequence)
        assertEquals(TimerState.Paused, f.game.state.value) // the try never restarts the clock
        assertFalse(tryEvent.clockRunning)
    }

    @Test
    fun `a repeated outcome tap never creates two results for one touchdown`() {
        val f = fixture()
        f.scoreTouchdown()

        val first = f.controller.recordTry(TryOutcome.ONE)
        val second = f.controller.recordTry(TryOutcome.TWO) // stray second tap after resolution

        assertNotNull(first)
        assertNull(second)
        assertEquals(1, f.history.eventsFor(f.matchId).count { it.kind == MatchEventKind.TRY })
        assertEquals(7, f.controller.scoreFor(TimeoutTeam.HOME))
    }

    @Test
    fun `a try without a pending touchdown is a no-op`() {
        val f = fixture()
        assertNull(f.controller.recordTry(TryOutcome.ONE))
        assertEquals(0, f.history.eventsFor(f.matchId).size)
    }

    @Test
    fun `process recreation restores the pending try and resolving it does not duplicate the result`() {
        val store = InMemoryMatchHistoryStore()
        val history = MatchHistoryRepository(store)
        val record = history.createMatch(MatchMode.TACKLE, 4, 0L)
        val game = TimerViewModel(scheduler).apply { startTimer(120_000L) }
        val period = MutableStateFlow(1)
        val first = TouchdownController(
            history, record.id, MatchMode.TACKLE, 120_000L, game, period, scheduler
        ) { 5_000L }
        val td = first.recordTouchdown()
        first.confirm(TimeoutTeam.HOME, 8)

        // Process death: a brand new repository and controller over the same durable store.
        val restored = TouchdownController(
            MatchHistoryRepository(store), record.id, MatchMode.TACKLE, 120_000L,
            TimerViewModel(scheduler).apply { startTimer(120_000L) }, period, scheduler
        ) { 9_000L }

        // The try action is restored: the confirmed touchdown still awaits its outcome.
        assertEquals(td.id, restored.pendingTryTarget()?.id)
        val resolved = restored.recordTry(TryOutcome.TWO)
        assertNotNull(resolved)
        assertEquals(td.id, resolved!!.referenceEventId)
        assertEquals(8, restored.scoreFor(TimeoutTeam.HOME))
        assertNull(restored.pendingTryTarget())
        // A further retry creates no second result.
        assertNull(restored.recordTry(TryOutcome.ONE))
        assertEquals(1, MatchHistoryRepository(store).eventsFor(record.id).count { it.kind == MatchEventKind.TRY })
    }

    @Test
    fun `a pending try draft captured before process death is completed instead of duplicated`() {
        val store = InMemoryMatchHistoryStore()
        val history = MatchHistoryRepository(store)
        val record = history.createMatch(MatchMode.TACKLE, 4, 0L)
        val game = TimerViewModel(scheduler).apply { startTimer(120_000L) }
        val period = MutableStateFlow(1)
        val controller = TouchdownController(
            history, record.id, MatchMode.TACKLE, 120_000L, game, period, scheduler
        ) { 5_000L }
        val td = controller.recordTouchdown()
        controller.confirm(TimeoutTeam.HOME, 8)
        // A crash between capture and resolution left the try pending in the durable store.
        val draft = history.recordEvent(
            record.id,
            MatchEventKind.TRY,
            EventCapture.Reading(1, 100_000L, false, 7_000L),
            values = mapOf(
                EVENT_VALUE_TEAM to TimeoutTeam.HOME.settingValue,
                EVENT_VALUE_TRY_OUTCOME to TryOutcome.TWO.settingValue,
            ),
            referenceEventId = td.id,
        )
        assertEquals(MatchEventStatus.PENDING, draft.status)

        val restored = TouchdownController(
            MatchHistoryRepository(store), record.id, MatchMode.TACKLE, 120_000L,
            TimerViewModel(scheduler).apply { startTimer(120_000L) }, period, scheduler
        ) { 9_000L }
        assertEquals(td.id, restored.pendingTryTarget()?.id) // still open: the draft is not counted

        val resolved = restored.recordTry(TryOutcome.TWO)

        assertEquals(draft.id, resolved!!.id) // the existing draft is completed, keeping its instant
        assertEquals(7_000L, resolved.capturedAtMs)
        assertEquals(100_000L, resolved.gameClockMs)
        assertEquals(MatchEventStatus.CONFIRMED, resolved.status)
        assertEquals(8, restored.scoreFor(TimeoutTeam.HOME))
        assertEquals(1, MatchHistoryRepository(store).eventsFor(record.id).count { it.kind == MatchEventKind.TRY })
    }

    @Test
    fun `a try after the period ended stays at zero in the touchdown period`() {
        // Flag, first half: the TD is confirmed, then the period ends before the try is tapped.
        val f = fixture(mode = MatchMode.FLAG, gameDurationMs = 480_000L)
        val td = f.scoreTouchdown()
        assertEquals(480_000L, td.gameClockMs)

        // The clock runs out (Finished, halftime pending) and later the period moves on with a
        // fresh preset; neither the break nor the next preset may be read as the try time.
        scheduler.latest().finish()
        assertEquals(TimerState.Finished, f.game.state.value)
        f.period.value = 2
        f.game.reset(480_000L) // the second half preset, Idle

        val tryEvent = f.controller.recordTry(TryOutcome.ONE)!!

        assertEquals(1, tryEvent.period) // the expired period, not the next one
        assertEquals(0L, tryEvent.gameClockMs) // 00:00, never the next period's preset
        assertFalse(tryEvent.clockRunning)
        assertEquals(td.id, tryEvent.referenceEventId)
        assertEquals(7, f.controller.scoreFor(TimeoutTeam.HOME))
    }

    @Test
    fun `the final touchdown at zero resolves its try and updates the archived game`() {
        val f = fixture(mode = MatchMode.FLAG, period = 2, gameDurationMs = 480_000L)
        // The second half runs out: the last touchdown is captured at zero.
        scheduler.latest().finish()
        assertEquals(TimerState.Finished, f.game.state.value)
        val td = f.controller.recordTouchdown()
        f.controller.confirm(TimeoutTeam.HOME, 8)
        assertEquals(0L, td.gameClockMs)
        assertEquals(2, td.period)

        // The match is archived, then the official resolves the try on the archived game.
        f.history.completeMatch(f.matchId)
        assertTrue(f.history.match(f.matchId)!!.completed)

        val tryEvent = f.controller.recordTry(TryOutcome.TWO)!!

        assertEquals(2, tryEvent.period)
        assertEquals(0L, tryEvent.gameClockMs)
        assertEquals(8, f.controller.scoreFor(TimeoutTeam.HOME)) // the archived score moved once
        assertEquals(0, f.controller.scoreFor(TimeoutTeam.AWAY))
    }

    @Test
    fun `process recreation keeps the open draft without duplicating it`() {
        val store = InMemoryMatchHistoryStore()
        val history = MatchHistoryRepository(store)
        val record = history.createMatch(MatchMode.TACKLE, 4, 0L)
        val game = TimerViewModel(scheduler).apply { startTimer(120_000L) }
        val period = MutableStateFlow(1)
        val first = TouchdownController(
            history, record.id, MatchMode.TACKLE, 120_000L, game, period, scheduler
        ) { 5_000L }
        val captured = first.recordTouchdown()

        // Process death: a brand new repository and controller over the same durable store.
        val restoredHistory = MatchHistoryRepository(store)
        val restoredGame = TimerViewModel(scheduler).apply { startTimer(120_000L) }
        val restored = TouchdownController(
            restoredHistory, record.id, MatchMode.TACKLE, 120_000L, restoredGame, period, scheduler
        ) { 9_000L }

        val open = restored.openTouchdown()
        assertNotNull(open)
        assertEquals(captured.id, open!!.id)
        assertEquals(1, restoredHistory.eventsFor(record.id).size)
        assertTrue(restored.confirm(TimeoutTeam.HOME, 8))
        assertEquals(6, restored.scoreFor(TimeoutTeam.HOME))
    }
}