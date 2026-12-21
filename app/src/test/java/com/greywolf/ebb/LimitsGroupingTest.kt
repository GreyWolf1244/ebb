package com.greywolf.ebb

import com.greywolf.ebb.core.*
import com.greywolf.ebb.ui.LimitsGrouping
import org.junit.Assert.assertEquals
import org.junit.Test

class LimitsGroupingTest {
    private val label: (String) -> String = { it.substringAfterLast('.') }

    @Test fun everyRuleShowsOnce() {
        val rules = listOf(
            LockRule(id = 1, pkg = "a.tank", style = LockStyle.PAUSE, origin = "daily_limit"),
            LockRule(id = 2, pkg = "a.tank", style = LockStyle.BREATHER),                       // same app, a lock
            LockRule(id = 3, pkg = "a.tank", style = LockStyle.PAUSE, limitMin = 30),           // second timer, same app+style (1.1.0 dropped it)
            LockRule(id = 4, pkg = "b.yt", style = LockStyle.HARD, whenMode = WhenMode.SCHEDULE),
            LockRule(id = 5, pkg = "b.yt", style = LockStyle.BREATHER, whenMode = WhenMode.OVER_LIMIT),
        )
        val (timers, locks) = LimitsGrouping.split(rules, label)
        assertEquals(listOf(1L, 3L, 5L), timers.map { it.id })
        assertEquals(listOf(2L, 4L), locks.map { it.id })
        assertEquals(rules.size, timers.size + locks.size)
    }
}
