package com.greywolf.ebb.ui

import com.greywolf.ebb.core.LockRule
import com.greywolf.ebb.core.LockStyle
import com.greywolf.ebb.core.WhenMode

/**
 * Splits the user's active lock rules into the Limits screen's two lists. Every rule lands in exactly one list (none are
 * merged or dropped, even several rules on the same app): limit-based rules (Pause + one more minute, or anything "over a
 * daily limit") are App timers; the rest (always / on a schedule) are Locks. Sorted by app name, then rule id, so the order
 * is stable.
 */
object LimitsGrouping {
    fun isTimer(r: LockRule) = r.style == LockStyle.PAUSE || r.whenMode == WhenMode.OVER_LIMIT

    fun split(active: List<LockRule>, label: (String) -> String): Pair<List<LockRule>, List<LockRule>> {
        val sorted = active.distinctBy { it.id }.sortedWith(compareBy<LockRule>({ label(it.pkg).lowercase() }, { it.id }))
        return sorted.partition(::isTimer)
    }
}
