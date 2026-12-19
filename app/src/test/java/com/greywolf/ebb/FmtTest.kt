package com.greywolf.ebb

import com.greywolf.ebb.core.Fmt
import org.junit.Assert.assertEquals
import org.junit.Test

class FmtTest {
    @Test fun formats() {
        assertEquals("3h 12m", Fmt.dur((3 * 60 + 12) * 60_000L))
        assertEquals("38m", Fmt.dur(38 * 60_000L))
        assertEquals("10:30 pm", Fmt.clock(22 * 60 + 30))
        assertEquals("12:00 am", Fmt.clock(0))
        assertEquals("7:00 am", Fmt.clock(7 * 60))
        assertEquals("1h 02m", Fmt.durPadded(62 * 60_000L))
        assertEquals("9–10 pm", Fmt.hourRange(21))
        assertEquals("11–12 am", Fmt.hourRange(23))
    }
}
