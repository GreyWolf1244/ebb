package com.greywolf.ebb

import com.greywolf.ebb.core.*
import org.junit.Assert.*
import org.junit.Test

class LockEngineTest {
    private val MIN = 60_000L
    private fun ctx(now: Long, fg: Boolean = true, delta: Long = 1000, usage: Long = 0, day: Int = 100, minute: Int = 16 * 60, dow: Int = 3, age: Int = 30, reset: Long = 0, winEnd: Long = 0) =
        TickCtx(now, day, minute, dow, fg, delta, usage, age, reset, winEnd)

    /** Simulate continuous foreground use in 1 s ticks. */
    private fun run(rule: LockRule, s0: RuleState, from: Long, seconds: Int, usage0: Long = 0, fg: Boolean = true): Triple<RuleState, Decision, Long> {
        var s = s0; var d: Decision = Decision.Allow; var t = from
        var usage = usage0
        repeat(seconds) {
            t += 1000; if (fg) usage += 1000
            val r = LockEngine.tick(rule, s, ctx(t, fg = fg, delta = if (fg) 1000 else 0, usage = usage))
            s = r.first; d = r.second
        }
        return Triple(s, d, t)
    }

    @Test fun breather_breaksAtSessionLength_thenSessionClockResets() {
        val rule = LockRule(id = 1, pkg = "yt", style = LockStyle.BREATHER, sessionMin = 20, breakSec = 45)
        val (s1, d1, t1) = run(rule, RuleState(), 0, 20 * 60)
        assertTrue("break after 20 min", d1 is Decision.Break)
        assertEquals(t1 + 45_000, (d1 as Decision.Break).endsAt)
        // During the break it stays a break, even while away.
        val (s2, d2, t2) = run(rule, s1, t1, 30, fg = false)
        assertTrue(d2 is Decision.Break)
        // After the break: back in, session clock reset to ~0.
        val (s3, d3, _) = run(rule, s2, t2, 20)
        assertEquals(Decision.Allow, d3)
        assertTrue("session clock reset", s3.sessionMs in 1..20_000)
        assertEquals(0L, s3.breakEndsAt)
    }

    @Test fun breather_notActiveOutsideSchedule() {
        val rule = LockRule(id = 1, pkg = "yt", sessionMin = 5, whenMode = WhenMode.SCHEDULE, days = Days.ALL, fromMin = 20 * 60, untilMin = 22 * 60)
        val (_, d, _) = run(rule, RuleState(), 0, 10 * 60) // ctx minute = 16:00 → outside window
        assertEquals(Decision.Allow, d)
    }

    @Test fun breather_steppingAwayCountsAsBreak() {
        val rule = LockRule(id = 1, pkg = "yt", sessionMin = 20, breakSec = 45)
        val (s1, _, t1) = run(rule, RuleState(), 0, 15 * 60)
        assertTrue(s1.sessionMs >= 15 * MIN - 1000)
        // Away 5 minutes, then come back
        val r = LockEngine.tick(rule, s1, ctx(t1 + 5 * MIN, delta = 1000))
        assertTrue("natural break resets session", r.first.sessionMs <= 1000)
    }

    @Test fun breather_easeInStartsAt10sAndGrows() {
        val rule = LockRule(pkg = "yt", breakSec = 66, easeIn = true)
        assertEquals(10, LockEngine.effectiveBreakSec(rule, 0))
        assertEquals(10 + 56 * 3 / 7, LockEngine.effectiveBreakSec(rule, 3))
        assertEquals(66, LockEngine.effectiveBreakSec(rule, 7))
        assertEquals(66, LockEngine.effectiveBreakSec(rule.copy(easeIn = false), 0))
    }

    @Test fun breather_skipOnlyWhenAllowed() {
        val s = RuleState(breakEndsAt = 99_999, sessionMs = 5)
        assertEquals(s, LockEngine.skipBreak(LockRule(pkg = "x", breakSkippable = false), s))
        assertEquals(0L, LockEngine.skipBreak(LockRule(pkg = "x", breakSkippable = true), s).breakEndsAt)
    }

    @Test fun pause_extraMinuteCapIsEnforced() {
        val rule = LockRule(id = 2, pkg = "dc", style = LockStyle.PAUSE, limitMin = 60, extraMin = 1, extraCap = 2)
        val over = 60 * MIN
        var s = RuleState()
        var r = LockEngine.tick(rule, s, ctx(1000, usage = over))
        assertTrue(r.second is Decision.Paused)
        assertEquals(2, (r.second as Decision.Paused).extrasLeft)
        s = r.first
        // Use extra #1
        s = LockEngine.requestExtra(rule, s, 2000)!!
        assertEquals(1, s.extrasUsed)
        val (s1, d1, t1) = run(rule, s, 2000, 30, usage0 = over)
        assertEquals(Decision.Allow, d1)
        val (s2, d2, t2) = run(rule, s1, t1, 31, usage0 = over + 30_000)
        assertTrue("paused again after the extra minute", d2 is Decision.Paused)
        assertEquals(1, (d2 as Decision.Paused).extrasLeft)
        // Use extra #2
        val s3 = LockEngine.requestExtra(rule, s2, t2)!!
        val (s4, d4, t4) = run(rule, s3, t2, 61, usage0 = over + 61_000)
        assertTrue(d4 is Decision.Paused)
        assertEquals(0, (d4 as Decision.Paused).extrasLeft)
        assertNull("cap reached", LockEngine.requestExtra(rule, s4, t4))
    }

    @Test fun pause_escalatingWaitDoublesAndGrantsAfterWait() {
        assertEquals(5, LockEngine.escalatingWaitSec(0))
        assertEquals(10, LockEngine.escalatingWaitSec(1))
        assertEquals(20, LockEngine.escalatingWaitSec(2))
        val rule = LockRule(id = 3, pkg = "dc", style = LockStyle.PAUSE, limitMin = 10, extraCap = 3, escalatingWait = true)
        val s = LockEngine.requestExtra(rule, RuleState(day = 100), 0)!!
        assertEquals(5000L, s.extraWaitEndsAt)
        assertEquals(0, s.extrasUsed)
        val mid = LockEngine.tick(rule, s, ctx(3000, usage = 10 * MIN))
        assertTrue("still waiting", mid.second is Decision.Paused)
        val done = LockEngine.tick(rule, mid.first, ctx(6000, usage = 10 * MIN))
        assertEquals(Decision.Allow, done.second)
        assertEquals(1, done.first.extrasUsed)
    }

    @Test fun pause_newDayResetsExtras_andCarryOver() {
        val rule = LockRule(id = 4, pkg = "dc", style = LockStyle.PAUSE, extraCap = 3, carryOver = true)
        val yesterday = RuleState(day = 100, extrasUsed = 1)
        val today = LockEngine.rollDay(rule, yesterday, 101)
        assertEquals(0, today.extrasUsed)
        assertEquals(2, today.carried)
        assertEquals(5, LockEngine.extrasLeft(rule, today))
        val noCarry = LockEngine.rollDay(rule.copy(carryOver = false), yesterday, 101)
        assertEquals(3, LockEngine.extrasLeft(rule, noCarry))
    }

    @Test fun hardLock_overLimitLocksUntilResetThenOpens() {
        val reset = 10 * 60 * MIN
        val rule = LockRule(id = 5, pkg = "ig", style = LockStyle.HARD, whenMode = WhenMode.OVER_LIMIT, limitMin = 30)
        val r1 = LockEngine.tick(rule, RuleState(), ctx(1000, usage = 29 * MIN, reset = reset))
        assertEquals(Decision.Allow, r1.second)
        val r2 = LockEngine.tick(rule, r1.first, ctx(2000, usage = 30 * MIN, reset = reset))
        assertTrue(r2.second is Decision.Locked)
        assertEquals(reset, (r2.second as Decision.Locked).opensAt)
        val r3 = LockEngine.tick(rule, r2.first, ctx(reset - 1, usage = 31 * MIN, reset = reset + 86_400_000))
        assertTrue("still locked before reset", r3.second is Decision.Locked)
        val r4 = LockEngine.tick(rule, r3.first, ctx(reset + 1, usage = 31 * MIN, reset = reset + 86_400_000))
        assertEquals("opens at reset time and stays open the rest of that day", Decision.Allow, r4.second)
        // Next day, over the limit again → locks again
        val r5 = LockEngine.tick(rule, r4.first, ctx(reset + 86_000_000, day = 101, usage = 31 * MIN, reset = reset + 2 * 86_400_000))
        assertTrue(r5.second is Decision.Locked)
    }

    @Test fun hardLock_scheduleOvernightWindow() {
        assertTrue(LockEngine.inWindow(Days.ALL, 22 * 60 + 30, 7 * 60, 3, 23 * 60))
        assertTrue(LockEngine.inWindow(Days.ALL, 22 * 60 + 30, 7 * 60, 4, 6 * 60))
        assertFalse(LockEngine.inWindow(Days.ALL, 22 * 60 + 30, 7 * 60, 4, 8 * 60))
        // Friday-only overnight window still covers early Saturday
        val fri = 1 shl 4
        assertTrue(LockEngine.inWindow(fri, 22 * 60, 6 * 60, 6, 2 * 60))
        assertFalse(LockEngine.inWindow(fri, 22 * 60, 6 * 60, 5, 2 * 60))
    }

    @Test fun hardLock_emergencyExitOnlyWhenAllowed() {
        val none = LockRule(id = 6, pkg = "ig", style = LockStyle.HARD, emergency = Emergency.NONE)
        assertEquals(0L, LockEngine.emergencyExit(none, RuleState(), 0).emergencyUntil)
        val phrase = none.copy(emergency = Emergency.PHRASE)
        val s = LockEngine.emergencyExit(phrase, RuleState(), 0)
        assertEquals(Decision.Allow, LockEngine.tick(phrase, s, ctx(60_000)).second)
        assertTrue(LockEngine.tick(phrase, s, ctx(16 * MIN)).second is Decision.Locked)
    }

    @Test fun stackedRules_strictestWins() {
        val d = LockEngine.strictest(listOf(Decision.Allow, Decision.Break(1, 0, 10, false, BreakVisual.COUNTDOWN, 1, 20), Decision.Locked(2, null, Emergency.NONE, 0, false, 0, "x")))
        assertTrue(d is Decision.Locked)
    }

    @Test fun disabledRuleAllows() {
        val rule = LockRule(pkg = "x", enabled = false, style = LockStyle.HARD)
        assertEquals(Decision.Allow, LockEngine.tick(rule, RuleState(), ctx(1)).second)
    }
}
