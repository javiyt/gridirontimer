package yt.javi.gridirontimer.presentation.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class MatchHistoryStoreTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun clearHistory() {
        context.getSharedPreferences("match_history_v1", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    private fun store() = SharedPrefsMatchHistoryStore(context)

    @Test
    fun `empty store loads an empty snapshot`() {
        val loaded = store().load()
        assertTrue(loaded.matches.isEmpty())
        assertTrue(loaded.events.isEmpty())
    }

    @Test
    fun `snapshot round-trips through persistence`() {
        val match = MatchRecord("m1", MatchMode.TACKLE, 1_000L, 4, completed = true)
        val event = MatchEvent(
            id = "e1",
            matchId = "m1",
            sequence = 1,
            kind = MatchEventKind.TOUCHDOWN,
            period = 2,
            gameClockMs = 34_000L,
            clockRunning = true,
            capturedAtMs = 9_000L,
            status = MatchEventStatus.CORRECTED,
            revision = 2,
            values = mapOf("team" to "Home", "points" to "6"),
        )
        val snapshot = MatchHistorySnapshot(listOf(match), listOf(event))

        store().save(snapshot)

        assertEquals(snapshot, store().load())
    }

    @Test
    fun `event reference and values survive a round trip`() {
        val event = MatchEvent(
            id = "e1",
            matchId = "m1",
            sequence = 1,
            kind = MatchEventKind.TRY,
            period = 1,
            gameClockMs = 5_000L,
            clockRunning = false,
            capturedAtMs = 7_000L,
            status = MatchEventStatus.PENDING,
            values = mapOf("result" to "missed"),
            referenceEventId = "td-1",
        )
        store().save(MatchHistorySnapshot(listOf(MatchRecord("m1", MatchMode.FLAG, 0L, 2)), listOf(event)))

        val loaded = store().load().events.single()
        assertEquals("td-1", loaded.referenceEventId)
        assertEquals(mapOf("result" to "missed"), loaded.values)
        assertEquals(MatchEventStatus.PENDING, loaded.status)
    }

    @Test
    fun `corrupt data loads as an empty snapshot instead of crashing`() {
        context.getSharedPreferences("match_history_v1", Context.MODE_PRIVATE)
            .edit().putString("history_v1", "{not json").commit()

        val loaded = SharedPrefsMatchHistoryStore(context).load()
        assertTrue(loaded.matches.isEmpty())
        assertTrue(loaded.events.isEmpty())
    }

    @Test
    fun `history is stored separately from the active match preferences`() {
        store().save(MatchHistorySnapshot(listOf(MatchRecord("m1", MatchMode.TACKLE, 0L, 4)), emptyList()))

        val historyPrefs = context.getSharedPreferences("match_history_v1", Context.MODE_PRIVATE)
        val activePrefs = context.getSharedPreferences("active_match_v1", Context.MODE_PRIVATE)

        assertTrue(historyPrefs.contains("history_v1"))
        assertFalse(activePrefs.contains("history_v1"))
    }
}