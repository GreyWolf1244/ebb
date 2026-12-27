package com.greywolf.ebb.core

/**
 * How a lock from the setup wizard is stored, kept pure so it is unit-tested: every field the wizard set (including
 * breakSkippable) must survive a new lock, a normal edit, and an edit queued by "changes take effect tomorrow".
 */
object RuleEdits {
    data class Save(val row: LockRule, val queued: Boolean)

    /** [old] is the stored rule being edited (null for a new lock). */
    fun save(old: LockRule?, edited: LockRule, now: Long, nextDayStart: Long): Save = when {
        old != null && old.noEdit && old.enabled ->
            Save(edited.copy(id = 0, origin = "pending:${old.id}", enabled = false, lockedUntil = nextDayStart), queued = true)
        old == null -> Save(edited.copy(createdAt = now), queued = false)
        else -> Save(edited, queued = false)
    }

    /** A queued edit [pending] replacing [orig] once its time comes. */
    fun applyPending(pending: LockRule, orig: LockRule): LockRule =
        pending.copy(id = orig.id, origin = orig.origin, enabled = true, lockedUntil = 0, createdAt = orig.createdAt)
}
