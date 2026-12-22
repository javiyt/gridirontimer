package yt.javi.gridirontimer.presentation

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import yt.javi.gridirontimer.presentation.viewmodel.EventCapture
import yt.javi.gridirontimer.presentation.viewmodel.AppTimerSettings
import yt.javi.gridirontimer.presentation.viewmodel.FakeCountdownScheduler
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventKind
import yt.javi.gridirontimer.presentation.viewmodel.MatchMode

/** Verifies the durable match-history wiring in [MatchSessions]: create, archive, restore and upgrade. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MatchSessionsHistoryTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val scheduler = FakeCountdownScheduler()
    private fun load(boot: Int = 1) = MatchSessions(context, scheduler, boot) { 1_000_000L }

    private fun reading(period: Int = 1, clockMs: Long = 60_000L) =
        EventCapture.Reading(period, clockMs, clockRunning = false, capturedAtMs = 0L)

    @Test
    fun beginCreatesADurableMatchRecordSeparateFromTheActiveClockSettings() {
        val store = load()
        store.begin(720_000, false) // Tackle: four quarters.

        val matchId = checkNotNull(store.currentMatchId)
        val record = checkNotNull(store.history.match(matchId))
        assertEquals(MatchMode.TACKLE, record.mode)
        assertEquals(4, record.periodCount)
        assertFalse(record.completed)
        assertEquals(1, store.history.matches().size)
        assertNotNull(store.current)
    }

    @Test
    fun endingAMatchArchivesItAndKeepsItsEventsForLaterReview() {
        val store = load()
        store.begin(720_000, true) // Flag: two halves.
        val matchId = checkNotNull(store.currentMatchId)
        val event = store.history.recordEvent(matchId, MatchEventKind.TOUCHDOWN, reading())
        store.history.confirmEvent(matchId, event.id)

        store.end()

        assertTrue(checkNotNull(store.history.match(matchId)).completed)
        assertEquals(listOf(matchId), store.history.archivedMatches().map { it.id })
        assertEquals(1, store.history.eventsFor(matchId).size)
        // The active preferences are cleared but the durable history survives.
        assertNull(store.current)
        assertNull(store.currentMatchId)
    }

    @Test
    fun restoringAProcessReusesTheMatchIdInsteadOfCreatingADuplicate() {
        val store = load()
        store.begin(720_000, false)
        val matchId = checkNotNull(store.currentMatchId)
        store.history.recordEvent(matchId, MatchEventKind.TIMEOUT, reading())

        val restored = load()

        assertEquals(matchId, restored.currentMatchId)
        assertEquals(1, restored.history.matches().size)
        assertEquals(1, restored.history.eventsFor(matchId).size)
    }

    @Test
    fun aLegacySessionWithoutAMatchIdIsUpgradedToADurableRecord() {
        // Simulate a session saved before match history existed: active prefs but no match id.
        context.getSharedPreferences("active_match_v1", Context.MODE_PRIVATE)
            .edit()
            .putLong("duration", 720_000)
            .putBoolean("flag", true)
            .putInt("period", 1)
            .putInt("boot", 1)
            .putLong("elapsed", 0)
            .putLong("wall", 1_000_000)
            .commit()

        val store = load()

        val matchId = checkNotNull(store.currentMatchId)
        val record = checkNotNull(store.history.match(matchId))
        assertEquals(MatchMode.FLAG, record.mode)
        assertEquals(2, record.periodCount)
        // The upgraded id is written back so the next restore reuses it instead of duplicating.
        assertEquals(
            matchId,
            context.getSharedPreferences("active_match_v1", Context.MODE_PRIVATE)
                .getString("matchId", null)
        )
    }

    @Test
    fun historySurvivesPeriodChanges() {
        val store = load()
        store.begin(5_000, false) // Tackle, short quarters.
        val match = checkNotNull(store.current)
        val matchId = checkNotNull(store.currentMatchId)
        store.history.recordEvent(matchId, MatchEventKind.TIMEOUT, reading(period = 1))

        match.game.startTimer(match.duration)
        scheduler.latest().finish() // Q1 expires and rolls into Q2.
        assertEquals(2, match.period.value)

        assertEquals(1, store.history.eventsFor(matchId).size)
        assertEquals(1, store.history.eventsFor(matchId).single().period)
        assertFalse(checkNotNull(store.history.match(matchId)).completed)
    }

    @Test
    fun aFullJornadaOfTwelveGamesStaysReadableAndTheThirteenthEvictsTheOldest() {
        val store = load()
        val ids = mutableListOf<String>()
        repeat(12) { game ->
            store.begin(720_000, true)
            val matchId = checkNotNull(store.currentMatchId)
            ids += matchId
            store.history.recordEvent(matchId, MatchEventKind.TOUCHDOWN, reading())
            store.end()
            // Starting the next game never erases the previous one.
            assertTrue(store.history.match(matchId)?.completed == true)
        }
        assertEquals(12, store.history.matches().size)
        ids.forEach { id -> assertEquals(1, store.history.eventsFor(id).size) }
        assertNull(store.history.eviction)

        // The thirteenth game completes the day beyond the cap: the oldest goes first.
        store.begin(720_000, true)
        val thirteenth = checkNotNull(store.currentMatchId)
        store.history.recordEvent(thirteenth, MatchEventKind.TOUCHDOWN, reading())
        store.end()

        assertEquals(12, store.history.matches().size)
        assertFalse(store.history.matches().any { it.id == ids.first() })
        assertEquals(ids.drop(1) + thirteenth, store.history.matches().map { it.id })
        assertEquals(listOf(ids.first()), store.history.eviction?.evictedMatchIds)
        // Every archived game of the day is still readable with its totals basis.
        assertEquals(1, store.history.eventsFor(thirteenth).size)
    }

    @Test
    fun thePerHalfAllowanceIsSnapshottedAtBeginAndIgnoresLaterSettingsChanges() {
        val previousFlag = AppTimerSettings.flagTimeoutsPerHalf
        val previousTackle = AppTimerSettings.tackleTimeoutsPerHalf
        try {
            AppTimerSettings.tackleTimeoutsPerHalf = 3
            val store = load()
            store.begin(720_000, false) // Tackle.
            val matchId = checkNotNull(store.currentMatchId)
            assertEquals(3, checkNotNull(store.history.match(matchId)).timeoutsPerHalf)
            assertEquals(3, checkNotNull(store.timeoutController).allowance)

            // A later Settings change applies to new matches, not this active one.
            AppTimerSettings.tackleTimeoutsPerHalf = 5
            assertEquals(3, checkNotNull(store.history.match(matchId)).timeoutsPerHalf)
            assertEquals(3, checkNotNull(store.timeoutController).allowance)

            // Restoring the process reuses the match and keeps its snapshotted allowance.
            val restored = load()
            assertEquals(3, checkNotNull(restored.timeoutController).allowance)
        } finally {
            AppTimerSettings.tackleTimeoutsPerHalf = previousTackle
            AppTimerSettings.flagTimeoutsPerHalf = previousFlag
        }
    }
}