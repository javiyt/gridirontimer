package yt.javi.gridirontimer.presentation.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchSyncAckTest {

    @Test
    fun `ids round-trip through the ack payload`() {
        val ids = listOf("m1", "m2", "m3")
        assertEquals(ids, MatchSyncAck.decode(MatchSyncAck.encode(ids)))
    }

    @Test
    fun `blank ids are dropped when encoding`() {
        assertEquals("m1\nm2", MatchSyncAck.encode(listOf("m1", " ", "", "m2")))
    }

    @Test
    fun `null or blank text decodes to an empty list so nothing is ever reset by accident`() {
        assertTrue(MatchSyncAck.decode(null).isEmpty())
        assertTrue(MatchSyncAck.decode("").isEmpty())
        assertTrue(MatchSyncAck.decode("\n \n").isEmpty())
    }

    @Test
    fun `decoding trims whitespace around each id`() {
        assertEquals(listOf("m1", "m2"), MatchSyncAck.decode(" m1 \n m2\n"))
    }
}