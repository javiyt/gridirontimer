package yt.javi.gridirontimer.mobile

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import yt.javi.gridirontimer.presentation.viewmodel.MatchEvent
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventKind
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventStatus
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistorySnapshot
import yt.javi.gridirontimer.presentation.viewmodel.MatchMode
import yt.javi.gridirontimer.presentation.viewmodel.MatchRecord

@RunWith(RobolectricTestRunner::class)
class PhoneMatchHistoryStoreTest {

    private fun context() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private fun snapshot() = MatchHistorySnapshot(
        matches = listOf(
            MatchRecord(
                id = "m1",
                mode = MatchMode.TACKLE,
                startedAtMs = 1_700_000_000_000L,
                periodCount = 4,
                completed = true,
                timeoutsPerHalf = 3,
            ),
        ),
        events = listOf(
            MatchEvent(
                id = "e1",
                matchId = "m1",
                sequence = 1,
                kind = MatchEventKind.TRY,
                period = 4,
                gameClockMs = 0L,
                clockRunning = false,
                capturedAtMs = 1_700_000_001_000L,
                status = MatchEventStatus.PENDING,
                values = mapOf("tryOutcome" to "two"),
                referenceEventId = "e0",
            ),
        ),
    )

    @Test
    fun `the phone copy round trips through its own preferences`() {
        val store = PhoneMatchHistoryStore(context())
        store.save(snapshot())
        assertEquals(snapshot(), PhoneMatchHistoryStore(context()).load())
    }

    @Test
    fun `an empty or corrupt phone copy loads as an empty snapshot`() {
        val store = PhoneMatchHistoryStore(context())
        assertEquals(MatchHistorySnapshot(), store.load())
        context().getSharedPreferences("phone_match_history_v1", android.content.Context.MODE_PRIVATE)
            .edit().putString("history_v1", "{broken").commit()
        assertEquals(MatchHistorySnapshot(), PhoneMatchHistoryStore(context()).load())
    }

    @Test
    fun `sync meta remembers the last successful sync and survives recreation`() {
        val meta = PrefsSyncMetaStore(context())
        assertNull(meta.lastSyncMs())
        meta.recordSync(1_700_000_999_000L)
        assertEquals(1_700_000_999_000L, PrefsSyncMetaStore(context()).lastSyncMs())
    }

    @Test
    fun `sync meta never collides with the history store`() {
        val store = PhoneMatchHistoryStore(context())
        store.save(snapshot())
        val meta = PrefsSyncMetaStore(context())
        meta.recordSync(5L)
        // Saving sync metadata must not disturb the match records.
        assertTrue(store.load().matches.isNotEmpty())
    }
}