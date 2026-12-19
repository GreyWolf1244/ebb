package com.greywolf.ebb.core

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class LockStyle { BREATHER, PAUSE, HARD }
enum class BreakVisual { COUNTDOWN, BREATHING, USAGE }
enum class WhenMode { ALWAYS, SCHEDULE, OVER_LIMIT }
enum class Emergency { NONE, PHRASE, WAIT }

/** Days bitmask: bit 0 = Monday ... bit 6 = Sunday. */
object Days {
    const val ALL = 0b1111111
    const val WEEKDAYS = 0b0011111
    const val WEEKEND = 0b1100000
    /** dayOfWeek: 1 = Monday ... 7 = Sunday (java.time convention). */
    fun has(mask: Int, dayOfWeek: Int) = mask and (1 shl (dayOfWeek - 1)) != 0
    fun label(mask: Int): String = when (mask) {
        ALL -> "Every day"
        WEEKDAYS -> "Weekdays"
        WEEKEND -> "Weekends"
        0 -> "No days"
        else -> listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
            .filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString(", ")
    }
}

/**
 * One lock on one app. Several rules may exist for the same app; they stack (the strictest decision wins).
 */
@Entity(tableName = "lock_rules")
data class LockRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pkg: String,
    val enabled: Boolean = true,
    val style: LockStyle = LockStyle.BREATHER,
    // Breather
    val sessionMin: Int = 20,
    val breakSec: Int = 45,
    val breakSkippable: Boolean = false,
    val breakVisual: BreakVisual = BreakVisual.BREATHING,
    val easeIn: Boolean = false,
    // Pause + one more minute
    val extraMin: Int = 1,
    val extraCap: Int = 3,
    val escalatingWait: Boolean = false,
    val carryOver: Boolean = false,
    // Hard lock
    val resetMinute: Int = 7 * 60,
    val emergency: Emergency = Emergency.NONE,
    val emergencyWaitSec: Int = 60,
    val noEdit: Boolean = false,
    // When it applies
    val whenMode: WhenMode = WhenMode.ALWAYS,
    val days: Int = Days.ALL,
    val fromMin: Int = 15 * 60,
    val untilMin: Int = 22 * 60 + 30,
    val limitMin: Int = 60,
    val createdAt: Long = 0,
    /** For "changes take effect tomorrow": edits saved before this time are queued. */
    val lockedUntil: Long = 0,
    /** user | daily_limit | insight */
    val origin: String = "user",
)

enum class Category(val label: String, val argb: Long) {
    VIDEO("Video", 0xFFFF8C6B),
    SOCIAL("Social", 0xFF7C8CFF),
    SCHOOL("School", 0xFF5FE3C0),
    MUSIC("Music", 0xFFF5C26B),
    GAMES("Games", 0xFFE0578F),
    PRODUCTIVITY("Productivity", 0xFF6BB8FF),
    CUSTOM("Custom", 0xFFB58CFF),
    OTHER("Other", 0xFF3A4152);

    val distracting get() = this == VIDEO || this == SOCIAL || this == GAMES
}

/** What the engine tells the enforcer to do with the foreground app right now. */
sealed interface Decision {
    val severity: Int

    data object Allow : Decision { override val severity = 0 }

    data class Break(
        val ruleId: Long, val endsAt: Long, val totalSec: Int, val skippable: Boolean,
        val visual: BreakVisual, val sessionNo: Int, val sessionMin: Int,
    ) : Decision { override val severity = 1 }

    data class Paused(
        val ruleId: Long, val limitMin: Int, val extrasLeft: Int, val extrasCap: Int,
        val extraMin: Int, val waitEndsAt: Long, val resetLabel: String,
    ) : Decision { override val severity = 2 }

    data class Locked(
        val ruleId: Long, val opensAt: Long?, val emergency: Emergency, val emergencyWaitSec: Int,
        val noEdit: Boolean, val setAt: Long, val reason: String,
    ) : Decision { override val severity = 3 }

    data class Focus(val endsAt: Long, val label: String, val canEnd: Boolean) : Decision { override val severity = 4 }
}
