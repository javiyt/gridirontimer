package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchHistoryContractTest {

    @Test
    fun `flag games map to halves and tackle games to quarters`() {
        assertEquals(MatchMode.FLAG, MatchMode.fromFlag(true))
        assertEquals(MatchMode.TACKLE, MatchMode.fromFlag(false))
    }

    @Test
    fun `generated ids are non-blank and collision-free in practice`() {
        val eventId = newMatchEventId()
        val recordId = newMatchRecordId()
        assertTrue(eventId.isNotBlank())
        assertTrue(recordId.isNotBlank())
        assertNotEquals(eventId, newMatchEventId())
        assertNotEquals(recordId, newMatchRecordId())
    }

    @Test
    fun `the volatile store keeps the last snapshot atomically`() {
        val store = InMemoryMatchHistoryStore()
        assertEquals(MatchHistorySnapshot(), store.load())

        val snapshot = MatchHistorySnapshot(
            matches = listOf(MatchRecord("m1", MatchMode.FLAG, 1L, 2)),
            events = emptyList(),
        )
        store.save(snapshot)
        assertEquals(snapshot, store.load())

        // A second save fully replaces the previous snapshot; no partial state survives.
        val empty = MatchHistorySnapshot()
        store.save(empty)
        assertEquals(empty, store.load())
    }
}