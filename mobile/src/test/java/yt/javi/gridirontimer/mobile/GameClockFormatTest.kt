package yt.javi.gridirontimer.mobile

import org.junit.Assert.assertEquals
import org.junit.Test

class GameClockFormatTest {

    @Test
    fun `clock readings format as minutes and seconds`() {
        assertEquals("0:00", GameClockFormat.format(0L))
        assertEquals("7:10", GameClockFormat.format(430_000L))
        assertEquals("6:53", GameClockFormat.format(413_000L))
        assertEquals("1:05", GameClockFormat.format(65_300L))
        assertEquals("10:00", GameClockFormat.format(600_000L))
    }

    @Test
    fun `negative readings never render as broken clocks`() {
        assertEquals("0:00", GameClockFormat.format(-5_000L))
    }
}