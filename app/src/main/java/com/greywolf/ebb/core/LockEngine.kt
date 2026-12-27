package com.greywolf.ebb.core

import kotlin.math.max
import kotlin.math.min

/** Per-rule runtime state. Persisted as JSON by the enforcer between ticks. */
data class RuleState(
    val day: Int = -1,
    val sessionMs: Long = 0,
    val lastFgAt: Long = 0,
    val breakEndsAt: Long = 0,
    val breaksTaken: Int = 0,
    val extrasUsed: Int = 0,
    val extraMsLeft: Long = 0,
    val extraWaitEndsAt: Long = 0,
    val carried: Int = 0,
    val hardLockedUntil: Long = 0,
    val hardTriggeredDay: Int = -1,
    val emergencyUntil: Long = 0,
)

/** Everything the engine needs to know about "now". Pure data so the engine is unit-testable. */
data class TickCtx(
    val now: Long,
    /** Tracking day index (epoch day of the user's day, honoring their day-start hour). */
    val day: Int,
    val minuteOfDay: Int,
    /** 1 = Monday ... 7 = Sunday */
    val dayOfWeek: Int,
    /** Is this rule's app in the foreground right now? */
    val foreground: Boolean,
    /** Foreground ms of this app since the previous tick. */
    val deltaMs: Long,
    /** Foreground ms of this app so far today. */
    val usageTodayMs: Long,
    /** Whole days since the rule was created (for ease-in). */
    val ruleAgeDays: Int = 30,
    /** Epoch ms of the next occurrence of the rule's reset minute. */
    val nextResetAt: Long = 0,
    /** Epoch ms when the current schedule window ends (if inside one). */
    val windowEndsAt: Long = 0,
)

object LockEngine {
    const val MIN = 60_000L

    fun inWindow(days: Int, fromMin: Int, untilMin: Int, dayOfWeek: Int, minuteOfDay: Int): Boolean {
        if (fromMin == untilMin) return Days.has(days, dayOfWeek)
        return if (fromMin < untilMin) {
            Days.has(days, dayOfWeek) && minuteOfDay >= fromMin && minuteOfDay < untilMin
        } else {
            val yesterday = if (dayOfWeek == 1) 7 else dayOfWeek - 1
            (Days.has(days, dayOfWeek) && minuteOfDay >= fromMin) || (Days.has(days, yesterday) && minuteOfDay < untilMin)
        }
    }

    fun isActive(rule: LockRule, ctx: TickCtx): Boolean = when (rule.whenMode) {
        WhenMode.ALWAYS -> true
        WhenMode.SCHEDULE -> inWindow(rule.days, rule.fromMin, rule.untilMin, ctx.dayOfWeek, ctx.minuteOfDay)
        WhenMode.OVER_LIMIT -> ctx.usageTodayMs >= rule.limitMin * MIN
    }

    /** Break length after ease-in: first week starts at 10 s and grows linearly to the chosen length. */
    fun effectiveBreakSec(rule: LockRule, ageDays: Int): Int {
        if (!rule.easeIn || ageDays >= 7 || rule.breakSec <= 10) return rule.breakSec
        return 10 + ((rule.breakSec - 10) * ageDays) / 7
    }

    fun escalatingWaitSec(extrasUsed: Int): Int = 5 * (1 shl min(extrasUsed, 8))

    /** Roll the state into a new day: reset counters, carry unused extras if enabled. */
    fun rollDay(rule: LockRule, s: RuleState, day: Int): RuleState {
        if (s.day == day) return s
        val carry = if (rule.carryOver && s.day >= 0 && s.day == day - 1) {
            max(0, min(rule.extraCap, rule.extraCap + s.carried - s.extrasUsed))
        } else 0
        return RuleState(
            day = day,
            lastFgAt = s.lastFgAt,
            sessionMs = s.sessionMs,
            breakEndsAt = s.breakEndsAt,
            carried = carry,
            hardLockedUntil = s.hardLockedUntil,
            hardTriggeredDay = s.hardTriggeredDay,
            emergencyUntil = s.emergencyUntil,
        )
    }

    fun tick(rule: LockRule, state: RuleState, ctx: TickCtx): Pair<RuleState, Decision> {
        var s = rollDay(rule, state, ctx.day)
        if (!rule.enabled) return s to Decision.Allow
        return when (rule.style) {
            LockStyle.BREATHER -> breather(rule, s, ctx)
            LockStyle.PAUSE -> pause(rule, s, ctx)
            LockStyle.HARD -> hard(rule, s, ctx)
        }
    }

    private fun breather(rule: LockRule, st: RuleState, ctx: TickCtx): Pair<RuleState, Decision> {
        var s = st
        val now = ctx.now
        // Still on a break: re-issue it with the same (ease-in adjusted) length so the progress bar and skip stay right.
        if (s.breakEndsAt > now) return s to breakDecision(rule, s, effectiveBreakSec(rule, ctx.ruleAgeDays))
        if (s.breakEndsAt != 0L) {
            // Break is over: you're back in and the session clock resets.
            s = s.copy(breakEndsAt = 0, sessionMs = 0)
        }
        if (!ctx.foreground) return s to Decision.Allow
        val breakMs = effectiveBreakSec(rule, ctx.ruleAgeDays) * 1000L
        val naturalGap = max(breakMs, MIN)
        if (s.lastFgAt > 0 && now - s.lastFgAt - ctx.deltaMs > naturalGap) {
            // Stepped away for at least a break's worth: that counts as the break.
            s = s.copy(sessionMs = 0)
        }
        s = s.copy(lastFgAt = now)
        if (!isActive(rule, ctx)) return s to Decision.Allow
        s = s.copy(sessionMs = s.sessionMs + ctx.deltaMs)
        if (s.sessionMs >= rule.sessionMin * MIN) {
            s = s.copy(breakEndsAt = now + breakMs, breaksTaken = s.breaksTaken + 1)
            return s to breakDecision(rule, s, (breakMs / 1000).toInt())
        }
        return s to Decision.Allow
    }

    private fun breakDecision(rule: LockRule, s: RuleState, total: Int = rule.breakSec) = Decision.Break(
        ruleId = rule.id, endsAt = s.breakEndsAt, totalSec = total, skippable = rule.breakSkippable,
        visual = rule.breakVisual, sessionNo = max(1, s.breaksTaken), sessionMin = rule.sessionMin,
    )

    fun extrasLeft(rule: LockRule, s: RuleState) = max(0, rule.extraCap + s.carried - s.extrasUsed)

    private fun pause(rule: LockRule, st: RuleState, ctx: TickCtx): Pair<RuleState, Decision> {
        var s = st
        val inWin = when (rule.whenMode) {
            WhenMode.SCHEDULE -> inWindow(rule.days, rule.fromMin, rule.untilMin, ctx.dayOfWeek, ctx.minuteOfDay)
            else -> true
        }
        val over = ctx.usageTodayMs >= rule.limitMin * MIN
        if (!inWin || !over) return s to Decision.Allow
        if (s.extraWaitEndsAt in 1..ctx.now) {
            s = s.copy(extraWaitEndsAt = 0, extrasUsed = s.extrasUsed + 1, extraMsLeft = rule.extraMin * MIN)
        }
        if (s.extraMsLeft > 0) {
            if (ctx.foreground) s = s.copy(extraMsLeft = max(0, s.extraMsLeft - ctx.deltaMs))
            if (s.extraMsLeft > 0) return s to Decision.Allow
        }
        return s to Decision.Paused(
            ruleId = rule.id, limitMin = rule.limitMin, extrasLeft = extrasLeft(rule, s), extrasCap = rule.extraCap + s.carried,
            extraMin = rule.extraMin, waitEndsAt = s.extraWaitEndsAt, resetLabel = "",
        )
    }

    /** User tapped "One more minute". Returns the new state (wait started or extra granted), or null if none left. */
    fun requestExtra(rule: LockRule, st: RuleState, now: Long): RuleState? {
        if (rule.style != LockStyle.PAUSE) return null
        if (st.extraWaitEndsAt > now || st.extraMsLeft > 0) return st
        if (extrasLeft(rule, st) <= 0) return null
        return if (rule.escalatingWait) {
            st.copy(extraWaitEndsAt = now + escalatingWaitSec(st.extrasUsed) * 1000L)
        } else {
            st.copy(extrasUsed = st.extrasUsed + 1, extraMsLeft = rule.extraMin * MIN)
        }
    }

    /**
     * User tapped "Skip this break". Only for a skippable Breather that is on a break: the break ends now and the
     * session clock restarts (so the next break is a full session away, not on the next tick).
     */
    fun skipBreak(rule: LockRule, st: RuleState, now: Long = System.currentTimeMillis()): RuleState =
        if (rule.style == LockStyle.BREATHER && rule.breakSkippable && st.breakEndsAt != 0L) st.copy(breakEndsAt = 0, sessionMs = 0, lastFgAt = now) else st

    private fun hard(rule: LockRule, st: RuleState, ctx: TickCtx): Pair<RuleState, Decision> {
        var s = st
        if (s.emergencyUntil > ctx.now) return s to Decision.Allow
        fun locked(opensAt: Long?, reason: String) = Decision.Locked(
            ruleId = rule.id, opensAt = opensAt, emergency = rule.emergency, emergencyWaitSec = rule.emergencyWaitSec,
            noEdit = rule.noEdit, setAt = rule.createdAt, reason = reason,
        )
        return when (rule.whenMode) {
            WhenMode.ALWAYS -> s to locked(null, "always")
            WhenMode.SCHEDULE ->
                if (inWindow(rule.days, rule.fromMin, rule.untilMin, ctx.dayOfWeek, ctx.minuteOfDay)) s to locked(ctx.windowEndsAt.takeIf { it > 0 }, "schedule")
                else s to Decision.Allow
            WhenMode.OVER_LIMIT -> {
                if (s.hardLockedUntil > ctx.now) return s to locked(s.hardLockedUntil, "limit")
                if (ctx.usageTodayMs >= rule.limitMin * MIN && s.hardTriggeredDay != ctx.day) {
                    s = s.copy(hardLockedUntil = ctx.nextResetAt, hardTriggeredDay = ctx.day)
                    if (s.hardLockedUntil > ctx.now) return s to locked(s.hardLockedUntil, "limit")
                }
                s to Decision.Allow
            }
        }
    }

    /** Emergency exit granted (after typing the phrase or waiting): open for 15 minutes. */
    fun emergencyExit(rule: LockRule, st: RuleState, now: Long): RuleState =
        if (rule.style == LockStyle.HARD && rule.emergency != Emergency.NONE) st.copy(emergencyUntil = now + 15 * MIN) else st

    /** Of several decisions (stacked rules, focus), the strictest wins. */
    fun strictest(decisions: List<Decision>): Decision {
        val top = decisions.maxOfOrNull { it.severity } ?: return Decision.Allow
        val tied = decisions.filter { it.severity == top }
        // Two Breathers on a break at once: an unskippable break beats a skippable one, then the longer one.
        // A skippable break only shows its skip button when no unskippable break is running for the same app.
        val breaks = tied.filterIsInstance<Decision.Break>()
        if (breaks.size == tied.size && breaks.size > 1) {
            return breaks.sortedWith(compareBy<Decision.Break> { it.skippable }.thenByDescending { it.endsAt }).first()
        }
        return tied.first()
    }
}
