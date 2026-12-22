package yt.javi.gridirontimer.presentation.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Field corrections from the match summary (#87): moving timeouts between teams, editing a
 * touchdown's team or jersey, changing a try outcome and voiding accidental entries — with the
 * acceptance guarantees the ticket asks for: correct half and totals, linked-try handling, exact
 * point deltas, identical totals after a recreation, repeated corrections, equal clock readings
 * and voided entries staying excluded.
 */
class MatchCorrectionsTest {
    private val scheduler = FakeCountdownScheduler()

    private class Fixture(
        val history: MatchHistoryRepository,
        val store: InMemoryMatchHistoryStore,
        val matchId: String,
        val timeouts: TimeoutController,
        val touchdowns: TouchdownController,
        val game: TimerViewModel,
        val period: MutableStateFlow<Int>,
    )

    private fun fixture(
        mode: MatchMode = MatchMode.TACKLE,
        allowance: Int = 2,
        period: Int = 1,
        gameDurationMs: Long = 120_000L,
    ): Fixture {
        val store = InMemoryMatchHistoryStore()
        val history = MatchHistoryRepository(store)
        val record = history.createMatch(mode, if (mode == MatchMode.FLAG) 2 else 4, 0L, allowance)
        val game = TimerViewModel(scheduler).apply { startTimer(gameDurationMs) }
        val periodFlow = MutableStateFlow(period)
        val timeouts = TimeoutController(
            history, record.id, mode, allowance, game, periodFlow, scheduler,
            TimeoutViewModel(scheduler)
        ) { 5_000L }
        val touchdowns = TouchdownController(
            history, record.id, mode, 120_000L, game, periodFlow, scheduler
        ) { 5_000L }
        return Fixture(history, store, record.id, timeouts, touchdowns, game, periodFlow)
    }

    private fun Fixture.score(team: TimeoutTeam): Int =
        TouchdownRules.scoreFor(team, history.countedEvents(matchId))

    private fun Fixture.event(id: String): MatchEvent =
        history.eventsFor(matchId).first { it.id == id }

    /** Records a confirmed HOME touchdown wearing jersey 8 with a +2 try and returns both events. */
    private fun Fixture.scoreTouchdownWithTry(): Pair<MatchEvent, MatchEvent> {
        val td = touchdowns.recordTouchdown()
        assertTrue(touchdowns.confirm(TimeoutTeam.HOME, 8))
        val tryEvent = touchdowns.recordTry(TryOutcome.TWO)
        assertNotNull(tryEvent)
        return td to tryEvent!!
    }

    @Test
    fun `reassigning a timeout between teams moves the half count and the match total exactly once`() {
        val f = fixture(allowance = 2)
        val timeout = f.timeouts.startTimeout(60_000L)
        assertTrue(f.timeouts.assign(TimeoutTeam.HOME))

        // Charged to HOME in the first half (Q1).
        assertEquals(1, f.timeouts.usageFor(TimeoutTeam.HOME).used)
        assertEquals(1, f.timeouts.totalUsed(TimeoutTeam.HOME))

        // Move to the third period: the event still belongs to the first half it was captured in.
        f.period.value = 3
        assertTrue(f.timeouts.reassign(timeout.id, TimeoutTeam.AWAY))

        // Second half: nobody has used a timeout yet.
        assertEquals(0, f.timeouts.usageFor(TimeoutTeam.HOME).used)
        assertEquals(0, f.timeouts.usageFor(TimeoutTeam.AWAY).used)

        // Back in the first half the charge moved from HOME to AWAY, exactly once.
        f.period.value = 1
        assertEquals(0, f.timeouts.usageFor(TimeoutTeam.HOME).used)
        assertEquals(1, f.timeouts.usageFor(TimeoutTeam.AWAY).used)
        assertEquals(0, f.timeouts.totalUsed(TimeoutTeam.HOME))
        assertEquals(1, f.timeouts.totalUsed(TimeoutTeam.AWAY))

        // The captured instant, period and sequence never change.
        val moved = f.event(timeout.id)
        assertEquals(1, moved.period)
        assertEquals(timeout.gameClockMs, moved.gameClockMs)
        assertEquals(timeout.sequence, moved.sequence)
        assertEquals("away", moved.values[EVENT_VALUE_TEAM])
    }

    @Test
    fun `reassigning a pending timeout confirms it and charges the team`() {
        val f = fixture()
        val timeout = f.timeouts.startTimeout(60_000L)
        assertEquals(MatchEventStatus.PENDING, timeout.status)
        assertNotNull(f.timeouts.openTimeoutEvent())

        assertTrue(f.timeouts.reassign(timeout.id, TimeoutTeam.AWAY))

        val charged = f.event(timeout.id)
        assertEquals(MatchEventStatus.CONFIRMED, charged.status)
        assertEquals("away", charged.values[EVENT_VALUE_TEAM])
        assertNull(f.timeouts.openTimeoutEvent())
        assertEquals(1, f.timeouts.usageFor(TimeoutTeam.AWAY).used)
    }

    @Test
    fun `reassigning or voiding a voided timeout and updating a voided touchdown are rejected`() {
        val f = fixture()
        val timeout = f.timeouts.startTimeout(60_000L)
        assertTrue(f.timeouts.assign(TimeoutTeam.HOME))
        assertTrue(f.timeouts.voidRecorded(timeout.id))
        assertFalse(f.timeouts.voidRecorded(timeout.id))
        assertFalse(f.timeouts.reassign(timeout.id, TimeoutTeam.AWAY))
        assertEquals(0, f.timeouts.totalUsed(TimeoutTeam.HOME))
        assertEquals(0, f.timeouts.totalUsed(TimeoutTeam.AWAY))

        val (td, _) = f.scoreTouchdownWithTry()
        assertTrue(f.touchdowns.voidTouchdown(td.id))
        assertFalse(f.touchdowns.updateTouchdown(td.id, TimeoutTeam.AWAY, 8))
        assertEquals(0, f.score(TimeoutTeam.HOME))
    }

    @Test
    fun `editing only the jersey changes neither the team nor the score`() {
        val f = fixture()
        val (td, tryEvent) = f.scoreTouchdownWithTry()
        assertEquals(8, f.score(TimeoutTeam.HOME))

        assertTrue(f.touchdowns.updateTouchdown(td.id, TimeoutTeam.HOME, 12))

        val updated = f.event(td.id)
        assertEquals(MatchEventStatus.CONFIRMED, updated.status)
        assertEquals("home", updated.values[EVENT_VALUE_TEAM])
        assertEquals("12", updated.values[TouchdownRules.EVENT_VALUE_JERSEY])
        // The score is derived from the event kind, so the jersey edit adds nothing.
        assertEquals(8, f.score(TimeoutTeam.HOME))
        assertEquals(0, f.score(TimeoutTeam.AWAY))
        // The linked try keeps its team and the captured times.
        assertEquals("home", f.event(tryEvent.id).values[EVENT_VALUE_TEAM])
        assertEquals(td.gameClockMs, f.event(tryEvent.id).gameClockMs)
    }

    @Test
    fun `moving a touchdown moves its linked try to the same team`() {
        val f = fixture()
        val (td, tryEvent) = f.scoreTouchdownWithTry()
        assertEquals(8, f.score(TimeoutTeam.HOME))

        assertTrue(f.touchdowns.updateTouchdown(td.id, TimeoutTeam.AWAY, 8))

        assertEquals("away", f.event(td.id).values[EVENT_VALUE_TEAM])
        assertEquals("away", f.event(tryEvent.id).values[EVENT_VALUE_TEAM])
        assertEquals(0, f.score(TimeoutTeam.HOME))
        assertEquals(8, f.score(TimeoutTeam.AWAY))
        // Both revisions moved once so the sync can resolve conflicts (#83).
        assertEquals(2, f.event(td.id).revision)
        assertEquals(2, f.event(tryEvent.id).revision)
    }

    @Test
    fun `correcting a try from +1 to +2 adds exactly one point and back removes one`() {
        val f = fixture()
        val (td, tryEvent) = f.run {
            val td = touchdowns.recordTouchdown()
            assertTrue(touchdowns.confirm(TimeoutTeam.HOME, 8))
            val tryEvent = touchdowns.recordTry(TryOutcome.ONE)!!
            td to tryEvent
        }
        assertEquals(7, f.score(TimeoutTeam.HOME))

        assertTrue(f.touchdowns.updateTryOutcome(tryEvent.id, TryOutcome.TWO))
        assertEquals(8, f.score(TimeoutTeam.HOME))

        assertTrue(f.touchdowns.updateTryOutcome(tryEvent.id, TryOutcome.ONE))
        assertEquals(7, f.score(TimeoutTeam.HOME))

        assertTrue(f.touchdowns.updateTryOutcome(tryEvent.id, TryOutcome.MISS))
        assertEquals(6, f.score(TimeoutTeam.HOME))

        assertTrue(f.touchdowns.updateTryOutcome(tryEvent.id, TryOutcome.NONE))
        assertEquals(6, f.score(TimeoutTeam.HOME))

        // A corrected try still counts, keeps its instant, period and link to the touchdown.
        val corrected = f.event(tryEvent.id)
        assertEquals(MatchEventStatus.CORRECTED, corrected.status)
        assertEquals(td.id, corrected.referenceEventId)
        assertEquals(td.gameClockMs, corrected.gameClockMs)
        assertEquals(td.sequence + 1, corrected.sequence)
    }

    @Test
    fun `voiding a touchdown voids its linked try and removes both from the totals`() {
        val f = fixture()
        val (td, tryEvent) = f.scoreTouchdownWithTry()
        assertEquals(8, f.score(TimeoutTeam.HOME))

        assertTrue(f.touchdowns.voidTouchdown(td.id))

        assertEquals(MatchEventStatus.VOIDED, f.event(td.id).status)
        assertEquals(MatchEventStatus.VOIDED, f.event(tryEvent.id).status)
        assertEquals(0, f.score(TimeoutTeam.HOME))
        // Both records stay in the history for review and sync.
        assertEquals(2, f.history.eventsFor(f.matchId).size)
        assertTrue(f.history.countedEvents(f.matchId).isEmpty())
        // The voided touchdown no longer reopens its try sequence.
        assertNull(f.touchdowns.pendingTryTarget())
    }

    @Test
    fun `voiding only the try keeps the touchdown and reopens the try sequence`() {
        val f = fixture()
        val (td, tryEvent) = f.scoreTouchdownWithTry()
        assertEquals(8, f.score(TimeoutTeam.HOME))

        assertTrue(f.touchdowns.voidTry(tryEvent.id))

        assertEquals(MatchEventStatus.VOIDED, f.event(tryEvent.id).status)
        assertEquals(MatchEventStatus.CONFIRMED, f.event(td.id).status)
        // The touchdown stays in the totals and its try can be entered again.
        assertEquals(6, f.score(TimeoutTeam.HOME))
        assertEquals(td.id, f.touchdowns.pendingTryTarget()?.id)

        val retry = f.touchdowns.recordTry(TryOutcome.TWO)
        assertNotNull(retry)
        assertEquals(8, f.score(TimeoutTeam.HOME))
        assertNull(f.touchdowns.pendingTryTarget())
    }

    @Test
    fun `repeated corrections keep the derived totals exact`() {
        val f = fixture()
        val (td, tryEvent) = f.scoreTouchdownWithTry() // HOME 6 + 2 = 8

        assertTrue(f.touchdowns.updateTryOutcome(tryEvent.id, TryOutcome.ONE)) // 7
        assertTrue(f.touchdowns.updateTryOutcome(tryEvent.id, TryOutcome.TWO)) // 8
        assertTrue(f.touchdowns.voidTry(tryEvent.id)) // 6, try reopens
        val retry = f.touchdowns.recordTry(TryOutcome.ONE)!! // 7
        assertTrue(f.touchdowns.updateTryOutcome(retry.id, TryOutcome.TWO)) // 8
        assertTrue(f.touchdowns.updateTouchdown(td.id, TimeoutTeam.AWAY, 8)) // move to AWAY

        assertEquals(0, f.score(TimeoutTeam.HOME))
        assertEquals(8, f.score(TimeoutTeam.AWAY))

        // A timeout cycles teams and ends charged to HOME, counted once.
        val timeout = f.timeouts.startTimeout(60_000L)
        assertTrue(f.timeouts.assign(TimeoutTeam.AWAY))
        assertTrue(f.timeouts.reassign(timeout.id, TimeoutTeam.HOME))
        assertTrue(f.timeouts.reassign(timeout.id, TimeoutTeam.AWAY))
        assertTrue(f.timeouts.reassign(timeout.id, TimeoutTeam.HOME))
        assertEquals(1, f.timeouts.totalUsed(TimeoutTeam.HOME))
        assertEquals(0, f.timeouts.totalUsed(TimeoutTeam.AWAY))
    }

    @Test
    fun `two events captured at the same clock reading stay distinct through corrections`() {
        val f = fixture(mode = MatchMode.TACKLE)
        scheduler.elapsed = 20_000L
        val td = f.touchdowns.recordTouchdown() // captured at 100_000, pauses the tackle clock
        assertTrue(f.touchdowns.confirm(TimeoutTeam.HOME, 8))
        val tryEvent = f.touchdowns.recordTry(TryOutcome.TWO)!! // same paused reading
        assertEquals(td.gameClockMs, tryEvent.gameClockMs)
        assertEquals(100_000L, td.gameClockMs)
        assertEquals(100_000L, tryEvent.gameClockMs)

        assertTrue(f.touchdowns.updateTryOutcome(tryEvent.id, TryOutcome.ONE))
        assertTrue(f.touchdowns.updateTouchdown(td.id, TimeoutTeam.AWAY, 8))

        val movedTd = f.event(td.id)
        val movedTry = f.event(tryEvent.id)
        // Equal readings stay equal and the two events stay distinct and ordered.
        assertEquals(movedTd.gameClockMs, movedTry.gameClockMs)
        assertEquals(100_000L, movedTry.gameClockMs)
        assertEquals(movedTd.capturedAtMs, movedTry.capturedAtMs)
        assertTrue(movedTd.sequence < movedTry.sequence)
        assertEquals(1, movedTd.period)
        assertEquals(1, movedTry.period)
        // The TD (6) plus the try corrected to +1 moved to AWAY.
        assertEquals(7, f.score(TimeoutTeam.AWAY))
    }

    @Test
    fun `totals are identical after a process recreation following corrections`() {
        val f = fixture()
        val (td, tryEvent) = f.scoreTouchdownWithTry()
        assertTrue(f.touchdowns.updateTryOutcome(tryEvent.id, TryOutcome.ONE)) // HOME 7
        assertTrue(f.touchdowns.updateTouchdown(td.id, TimeoutTeam.AWAY, 8)) // move to AWAY
        val timeout = f.timeouts.startTimeout(60_000L)
        assertTrue(f.timeouts.assign(TimeoutTeam.AWAY))
        assertTrue(f.timeouts.reassign(timeout.id, TimeoutTeam.HOME))
        assertTrue(f.touchdowns.voidTry(tryEvent.id)) // the try reopens for the AWAY touchdown
        f.touchdowns.recordTry(TryOutcome.TWO) // AWAY 6 + 2 = 8

        // A fresh repository over the same store restores the corrected history.
        val restored = MatchHistoryRepository(f.store)
        assertEquals(
            TouchdownRules.scoreFor(TimeoutTeam.AWAY, f.history.countedEvents(f.matchId)),
            TouchdownRules.scoreFor(TimeoutTeam.AWAY, restored.countedEvents(f.matchId))
        )
        assertEquals(
            TouchdownRules.scoreFor(TimeoutTeam.HOME, f.history.countedEvents(f.matchId)),
            TouchdownRules.scoreFor(TimeoutTeam.HOME, restored.countedEvents(f.matchId))
        )
        // The touchdown and its try moved to AWAY: AWAY scores 6 + 2, HOME keeps nothing.
        assertEquals(8, TouchdownRules.scoreFor(TimeoutTeam.AWAY, restored.countedEvents(f.matchId)))
        assertEquals(0, TouchdownRules.scoreFor(TimeoutTeam.HOME, restored.countedEvents(f.matchId)))
        // Pending entries and statuses survive the recreation without duplication.
        assertEquals(f.history.eventsFor(f.matchId), restored.eventsFor(f.matchId))
    }

    @Test
    fun `voided entries stay excluded from totals after a reload`() {
        val f = fixture()
        val (td, tryEvent) = f.scoreTouchdownWithTry()
        assertTrue(f.touchdowns.voidTouchdown(td.id))

        val restored = MatchHistoryRepository(f.store)
        assertTrue(restored.countedEvents(f.matchId).isEmpty())
        assertEquals(0, restored.totalOf(f.matchId, MatchEventKind.TOUCHDOWN))
        assertEquals(0, restored.totalOf(f.matchId, MatchEventKind.TRY))
        // The voided records are still there, tagged voided, for review and sync.
        assertEquals(
            listOf(MatchEventStatus.VOIDED, MatchEventStatus.VOIDED),
            restored.eventsFor(f.matchId).map { it.status }
        )
        // Revisions survive the round trip exactly (#83).
        assertEquals(
            f.history.eventsFor(f.matchId).map { it.revision },
            restored.eventsFor(f.matchId).map { it.revision }
        )
    }

    @Test
    fun `corrections reject unknown ids, wrong kinds and voided records`() {
        val f = fixture()
        val (td, tryEvent) = f.scoreTouchdownWithTry()

        // Unknown ids are rejected everywhere.
        assertFalse(f.touchdowns.updateTouchdown("nope", TimeoutTeam.HOME, 8))
        assertFalse(f.touchdowns.updateTryOutcome("nope", TryOutcome.TWO))
        assertFalse(f.touchdowns.voidTouchdown("nope"))
        assertFalse(f.touchdowns.voidTry("nope"))
        assertFalse(f.timeouts.reassign("nope", TimeoutTeam.AWAY))
        assertFalse(f.timeouts.voidRecorded("nope"))

        // A correction only applies to its own kind of event.
        assertFalse(f.touchdowns.updateTouchdown(tryEvent.id, TimeoutTeam.HOME, 8))
        assertFalse(f.touchdowns.updateTryOutcome(td.id, TryOutcome.TWO))
        assertFalse(f.touchdowns.voidTouchdown(tryEvent.id))
        assertFalse(f.touchdowns.voidTry(td.id))
        val timeout = f.timeouts.startTimeout(60_000L)
        assertTrue(f.timeouts.assign(TimeoutTeam.HOME))
        assertFalse(f.timeouts.reassign(td.id, TimeoutTeam.AWAY))
        assertFalse(f.timeouts.voidRecorded(td.id))

        // Voided records stay voided: nothing resurrects them.
        assertTrue(f.touchdowns.voidTry(tryEvent.id))
        assertFalse(f.touchdowns.updateTryOutcome(tryEvent.id, TryOutcome.TWO))
        assertFalse(f.touchdowns.voidTry(tryEvent.id))
        assertTrue(f.touchdowns.voidTouchdown(td.id))
        assertFalse(f.touchdowns.updateTouchdown(td.id, TimeoutTeam.AWAY, 8))
        assertTrue(f.timeouts.voidRecorded(timeout.id))
        assertFalse(f.timeouts.reassign(timeout.id, TimeoutTeam.AWAY))
        assertFalse(f.timeouts.voidRecorded(timeout.id))
    }

    @Test
    fun `corrections never replay clock actions and leave the clock state untouched`() {
        // Flag above the two-minute window: the touchdown sequence keeps the clock running.
        val f = fixture(mode = MatchMode.FLAG, gameDurationMs = 600_000L)
        scheduler.elapsed = 20_000L
        f.touchdowns.recordTouchdown()
        f.touchdowns.confirm(TimeoutTeam.HOME, 8)
        f.touchdowns.recordTry(TryOutcome.TWO)
        assertEquals(TimerState.Running, f.game.state.value)
        val renderedBefore = f.game.time.value

        val (td, tryEvent) = f.history.eventsFor(f.matchId).let { events ->
            events.first { it.kind == MatchEventKind.TOUCHDOWN } to
                events.first { it.kind == MatchEventKind.TRY }
        }
        // The capture came from the deadline, not the stale rendered tick.
        assertEquals(580_000L, td.gameClockMs)
        f.touchdowns.updateTryOutcome(tryEvent.id, TryOutcome.ONE)
        f.touchdowns.updateTouchdown(td.id, TimeoutTeam.AWAY, 8)
        f.touchdowns.voidTry(tryEvent.id)

        // No correction pauses, restarts or moves the game clock.
        assertEquals(TimerState.Running, f.game.state.value)
        assertEquals(renderedBefore, f.game.time.value)

        // A paused tackle clock stays paused through the same corrections.
        scheduler.elapsed = 0L // a fresh clock for the second fixture
        val paused = fixture() // deadline = 120_000
        scheduler.elapsed = 20_000L
        paused.touchdowns.recordTouchdown() // tackles always pause
        paused.touchdowns.confirm(TimeoutTeam.HOME, 8)
        val pausedTry = paused.touchdowns.recordTry(TryOutcome.TWO)!!
        assertEquals(TimerState.Paused, paused.game.state.value)
        assertEquals(100_000L, paused.game.time.value)
        paused.touchdowns.updateTryOutcome(pausedTry.id, TryOutcome.ONE)
        paused.touchdowns.voidTouchdown(pausedTry.referenceEventId!!)
        assertEquals(TimerState.Paused, paused.game.state.value)
        assertEquals(100_000L, paused.game.time.value)
    }
}