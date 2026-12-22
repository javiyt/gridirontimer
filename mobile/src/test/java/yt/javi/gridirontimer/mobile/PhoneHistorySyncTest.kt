package yt.javi.gridirontimer.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import yt.javi.gridirontimer.presentation.viewmodel.EVENT_VALUE_TEAM
import yt.javi.gridirontimer.presentation.viewmodel.InMemoryMatchHistoryStore
import yt.javi.gridirontimer.presentation.viewmodel.MatchEvent
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventKind
import yt.javi.gridirontimer.presentation.viewmodel.MatchEventStatus
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistoryJson
import yt.javi.gridirontimer.presentation.viewmodel.MatchHistorySnapshot
import yt.javi.gridirontimer.presentation.viewmodel.MatchMode
import yt.javi.gridirontimer.presentation.viewmodel.MatchRecord
import yt.javi.gridirontimer.presentation.viewmodel.MatchSyncAck
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutCounts
import yt.javi.gridirontimer.presentation.viewmodel.TimeoutTeam
import yt.javi.gridirontimer.presentation.viewmodel.TouchdownRules

class PhoneHistorySyncTest {

    private class FakeBridge : HistoryDataBridge {
        var attachCount = 0
        var onPayload: ((String?) -> Unit)? = null
        var detached = false

        override fun attach(onPayload: (String?) -> Unit) {
            attachCount += 1
            this.onPayload = onPayload
        }

        override fun detach() {
            detached = true
        }
    }

    private class FakeMeta : SyncMetaStore {
        var lastSync: Long? = null
        override fun lastSyncMs(): Long? = lastSync
        override fun recordSync(ms: Long) {
            lastSync = ms
        }
    }

    private class FakeAckBridge : SyncAckBridge {
        val payloads = mutableListOf<String>()
        override fun send(payload: String) {
            payloads += payload
        }
    }

    private fun snapshot(
        matches: List<MatchRecord> = listOf(MatchRecord("m1", MatchMode.FLAG, 1_700_000_000_000L, 2, completed = true)),
        events: List<MatchEvent> = listOf(
            MatchEvent(
                id = "e1",
                matchId = "m1",
                sequence = 1,
                kind = MatchEventKind.TOUCHDOWN,
                period = 1,
                gameClockMs = 0L,
                clockRunning = false,
                capturedAtMs = 1_700_000_001_000L,
                status = MatchEventStatus.CONFIRMED,
                revision = 0,
                values = mapOf(EVENT_VALUE_TEAM to TimeoutTeam.HOME.settingValue),
            ),
        ),
    ) = MatchHistorySnapshot(matches, events)

    private data class Parts(
        val store: InMemoryMatchHistoryStore,
        val bridge: FakeBridge,
        val meta: FakeMeta,
        val ack: FakeAckBridge,
    )

    private fun fixture(): Pair<PhoneHistorySync, Parts> {
        val store = InMemoryMatchHistoryStore()
        val bridge = FakeBridge()
        val meta = FakeMeta()
        val ack = FakeAckBridge()
        return PhoneHistorySync(store, meta, bridge, ack, now = { 42_000L }) to Parts(store, bridge, meta, ack)
    }

    @Test
    fun `start subscribes to the bridge and a payload merges into the stored copy`() {
        val (sync, parts) = fixture()
        val (store, bridge, meta) = parts
        sync.start()
        assertEquals(1, bridge.attachCount)

        bridge.onPayload?.invoke(MatchHistoryJson.serialize(snapshot()))

        assertEquals(1, store.load().matches.size)
        assertEquals(1, store.load().events.size)
        assertEquals(42_000L, meta.lastSync)
        assertEquals(42_000L, sync.state.value.lastSyncMs)
        assertFalse(sync.state.value.syncFailed)
    }

    @Test
    fun `retry reattaches so the platform redelivers the latest durable snapshot`() {
        val (sync, parts) = fixture()
        val (_, bridge, _) = parts
        sync.start()
        sync.retry()
        assertEquals(2, bridge.attachCount)
    }

    @Test
    fun `a replayed older revision cannot duplicate a score or resurrect a voided event`() {
        val (sync, parts) = fixture()
        val (store, bridge, _) = parts
        sync.start()

        // The watch confirms, then corrects (revision 1) and finally voids (revision 2).
        bridge.onPayload?.invoke(MatchHistoryJson.serialize(snapshot(events = listOf(snapshot().events[0].copy(revision = 0)))))
        bridge.onPayload?.invoke(
            MatchHistoryJson.serialize(
                snapshot(
                    events = listOf(
                        snapshot().events[0].copy(
                            revision = 2,
                            status = MatchEventStatus.VOIDED,
                        )
                    )
                )
            )
        )
        // A late, stale replay of the original confirmed event arrives afterwards.
        bridge.onPayload?.invoke(MatchHistoryJson.serialize(snapshot()))

        val stored = store.load()
        assertEquals(1, stored.events.size)
        assertEquals(MatchEventStatus.VOIDED, stored.events.single().status)
        assertEquals(2, stored.events.single().revision)
        // Voided events never count: the mirror shows no points.
        assertEquals(0, TouchdownRules.scoreFor(TimeoutTeam.HOME, stored.events))
    }

    @Test
    fun `corrupt payload marks sync failed and never deletes the local copy`() {
        val (sync, parts) = fixture()
        val (store, bridge, meta) = parts
        sync.start()
        bridge.onPayload?.invoke(MatchHistoryJson.serialize(snapshot()))
        val before = store.load()

        bridge.onPayload?.invoke("{corrupt")

        assertTrue(sync.state.value.syncFailed)
        assertEquals(before, store.load())
        assertEquals(42_000L, meta.lastSync)
    }

    @Test
    fun `a removed or empty item is ignored without touching state`() {
        val (sync, parts) = fixture()
        val (_, bridge, meta) = parts
        sync.start()

        bridge.onPayload?.invoke(null)

        assertNull(meta.lastSync)
        assertNull(sync.state.value.lastSyncMs)
        assertFalse(sync.state.value.syncFailed)
    }

    @Test
    fun `pending entries on the mirror never count as confirmed points or team timeouts`() {
        val (sync, parts) = fixture()
        val (_, bridge, _) = parts
        sync.start()
        val pending = snapshot(
            events = listOf(
                snapshot().events[0],
                MatchEvent(
                    id = "e2",
                    matchId = "m1",
                    sequence = 2,
                    kind = MatchEventKind.TIMEOUT,
                    period = 1,
                    gameClockMs = 60_000L,
                    clockRunning = true,
                    capturedAtMs = 1_700_000_002_000L,
                    status = MatchEventStatus.PENDING,
                    values = mapOf(EVENT_VALUE_TEAM to TimeoutTeam.AWAY.settingValue),
                ),
            )
        )
        bridge.onPayload?.invoke(MatchHistoryJson.serialize(pending))

        val stored = sync.state.value.snapshot
        assertEquals(TouchdownRules.TOUCHDOWN_POINTS, TouchdownRules.scoreFor(TimeoutTeam.HOME, stored.events))
        assertEquals(0, TimeoutCounts.totalUsed(TimeoutTeam.AWAY, stored.events))
    }

    @Test
    fun `a merged payload acknowledges exactly the applied match ids to the watch`() {
        val (sync, parts) = fixture()
        val (_, bridge, _) = parts
        val ack = parts.ack
        sync.start()

        bridge.onPayload?.invoke(MatchHistoryJson.serialize(snapshot()))

        assertEquals(listOf(MatchSyncAck.encode(listOf("m1"))), ack.payloads)
    }

    @Test
    fun `a corrupt payload acknowledges nothing so the watch keeps its copy`() {
        val (sync, parts) = fixture()
        val (_, bridge, _) = parts
        val ack = parts.ack
        sync.start()

        bridge.onPayload?.invoke("{corrupt")

        assertTrue(ack.payloads.isEmpty())
    }

    @Test
    fun `two matches sync and archive independently without cross-talk`() {
        val (sync, parts) = fixture()
        val (store, bridge, _) = parts
        sync.start()
        val matchA = MatchRecord("a", MatchMode.TACKLE, 1L, 4, completed = true)
        val matchB = MatchRecord("b", MatchMode.FLAG, 2L, 2, completed = false)
        bridge.onPayload?.invoke(MatchHistoryJson.serialize(snapshot(matches = listOf(matchA, matchB))))
        // Watch archives match B later; the active snapshot for A must not roll it back.
        bridge.onPayload?.invoke(
            MatchHistoryJson.serialize(
                snapshot(matches = listOf(matchA, matchB.copy(completed = true)))
            )
        )
        assertEquals(2, store.load().matches.size)
        assertTrue(store.load().matches.first { it.id == "b" }.completed)
    }
}