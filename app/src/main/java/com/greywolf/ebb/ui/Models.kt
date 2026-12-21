package com.greywolf.ebb.ui

import com.greywolf.ebb.core.*
import com.greywolf.ebb.data.FocusPreset
import com.greywolf.ebb.data.FocusState
import com.greywolf.ebb.data.Schedule

data class CatSlice(val category: Category, val ms: Long, val name: String = category.label)

data class AppUsageUi(
    val pkg: String,
    val label: String,
    val category: Category,
    val todayMs: Long,
    val opens: Int = 0,
    val notifications: Int = 0,
)

data class TodayUi(
    val dateLabel: String = "",
    val totalMs: Long = 0,
    /** Average of the previous 7 days (0 if no history). */
    val avgMs: Long = 0,
    val slices: List<CatSlice> = emptyList(),
    val pickups: Int = 0,
    val firstPickup: String = "—",
    val notifications: Int = 0,
    val notificationsKnown: Boolean = false,
    val topApps: List<AppUsageUi> = emptyList(),
    val loading: Boolean = true,
)

enum class Period(val label: String) { WEEK("Week"), MONTH("Month"), YEAR("Year") }

data class TrendsUi(
    val period: Period = Period.WEEK,
    val rangeLabel: String = "",
    val avgMs: Long = 0,
    val deltaPct: Int? = null,
    val bars: List<Pair<String, Long>> = emptyList(),
    val highlightIndex: Int = -1,
    val slices: List<CatSlice> = emptyList(),
    val heat: List<FloatArray> = emptyList(),
    val peakLabel: String? = null,
)

data class InsightsUi(
    val score: BalanceScore = BalanceScore(100, 0, ""),
    val cards: List<Insight> = emptyList(),
    val hasData: Boolean = false,
)

data class AppDetailUi(
    val pkg: String,
    val label: String,
    val category: Category,
    val todayMs: Long = 0,
    val vsAvgMin: Int = 0,
    val week: List<Pair<String, Long>> = emptyList(),
    val avgSessionMs: Long = 0,
    val longestMs: Long = 0,
    val notifications: Int = 0,
    val opensToday: Int = 0,
    val dailyLimitOn: Boolean = false,
    val dailyLimitMin: Int = 60,
    val nudgeOn: Boolean = false,
    val nudgeMin: Int = 20,
    val bundled: Boolean = false,
    val rules: List<LockRule> = emptyList(),
)

data class TimerUi(
    val pkg: String, val label: String, val usedMs: Long, val limitMin: Int, val style: LockStyle, val ruleId: Long, val enabled: Boolean,
    val whenMode: WhenMode = WhenMode.ALWAYS, val days: Int = Days.ALL, val fromMin: Int = 0, val untilMin: Int = 0,
)

data class LimitsUi(
    val preset: FocusPreset? = null,
    val presets: List<FocusPreset> = emptyList(),
    val focusMinutes: Int = 45,
    val pausedCount: Int = 0,
    val timers: List<TimerUi> = emptyList(),
    val otherLocks: List<TimerUi> = emptyList(),
    val schedules: List<Schedule> = emptyList(),
    val focus: FocusState = FocusState(),
    val locksCanShow: Boolean = true,
)

data class PermState(
    val usage: Boolean = false,
    val notifications: Boolean = false,
    val overlay: Boolean = false,
    val accessibility: Boolean = false,
    val postNotifications: Boolean = true,
)

data class FocusAppUi(val pkg: String, val label: String)
