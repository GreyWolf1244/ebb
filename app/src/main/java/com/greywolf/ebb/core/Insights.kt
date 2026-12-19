package com.greywolf.ebb.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One app on one day, as the insights engine sees it. */
data class AppDay(
    val pkg: String,
    val label: String,
    val category: Category,
    val day: Int,
    val fgMs: Long,
    val sessions: Int = 0,
    val longestMs: Long = 0,
    /** Foreground ms between 11 pm and 4 am. */
    val lateMs: Long = 0,
    /** Sessions shorter than a minute. */
    val quickChecks: Int = 0,
    /** Quick checks that started within 2 min of a notification from the same app. */
    val quickAfterNotif: Int = 0,
    val notifications: Int = 0,
)

enum class InsightType(val label: String, val blurb: String) {
    LONG_SESSIONS("Long sessions", "Apps you stay in for a long time at once"),
    LATE_NIGHT("Late nights", "Use after 11 pm"),
    QUICK_CHECKS("Quick checks", "Lots of short checks after notifications"),
    SPIKES("Spikes", "An app jumping up from last week"),
    WINS("Wins", "Things that are going well"),
}

enum class Strictness(val label: String, val factor: Double) { GENTLE("Gentle", 1.4), BALANCED("Balanced", 1.0), STRICT("Strict", 0.7) }

sealed interface InsightAction {
    data class Nudge(val pkg: String, val minutes: Int) : InsightAction
    data class WindDown(val fromMin: Int, val untilMin: Int) : InsightAction
    data class Bundle(val pkg: String) : InsightAction
    data class Limit(val pkg: String, val minutes: Int) : InsightAction
    data object None : InsightAction
}

data class Insight(
    val key: String,
    val type: InsightType,
    val tag: String,
    val title: String,
    val body: String,
    val actionLabel: String?,
    val action: InsightAction,
    /** Bigger = more important. */
    val weight: Double,
    val pkg: String? = null,
)

data class InsightConfig(
    val types: Set<InsightType> = InsightType.entries.toSet(),
    val strictness: Strictness = Strictness.BALANCED,
    val maxCards: Int = 3,
)

data class ExistingSetup(
    val nudgePkgs: Set<String> = emptySet(),
    val limitPkgs: Set<String> = emptySet(),
    val bundledPkgs: Set<String> = emptySet(),
    val hasWindDown: Boolean = false,
    val dismissed: Set<String> = emptySet(),
)

data class BalanceScore(val score: Int, val delta: Int, val note: String)

object InsightsEngine {
    private const val MIN = 60_000L

    fun fmtMin(min: Int): String = if (min >= 60) "${min / 60}h ${min % 60}m".replace(" 0m", "") else "$min min"

    private fun daysIn(list: List<AppDay>) = max(1, list.map { it.day }.distinct().size)

    fun generate(thisWeek: List<AppDay>, lastWeek: List<AppDay>, cfg: InsightConfig, have: ExistingSetup): List<Insight> {
        val out = mutableListOf<Insight>()
        val f = cfg.strictness.factor
        val days = daysIn(thisWeek)
        val byApp = thisWeek.groupBy { it.pkg }
        val lastByApp = lastWeek.groupBy { it.pkg }

        if (InsightType.LONG_SESSIONS in cfg.types) {
            byApp.values.mapNotNull { list ->
                val sessions = list.sumOf { it.sessions }
                if (sessions < 5) return@mapNotNull null
                val avgMin = list.sumOf { it.fgMs } / sessions / MIN
                if (avgMin < 20 * f || list.first().category == Category.SCHOOL) return@mapNotNull null
                val first = list.first()
                if (first.pkg in have.nudgePkgs) return@mapNotNull null
                val n = max(10, ((avgMin * 0.55) / 5).toInt() * 5)
                Insight(
                    key = "long:${first.pkg}", type = InsightType.LONG_SESSIONS, tag = "Long sessions",
                    title = "${first.label} sessions are running $avgMin min on average.",
                    body = "A gentle nudge partway through makes it easier to stop on your own terms.",
                    actionLabel = "Nudge me at $n min", action = InsightAction.Nudge(first.pkg, n),
                    weight = avgMin.toDouble() * sessions / days, pkg = first.pkg,
                )
            }.let(out::addAll)
        }

        if (InsightType.LATE_NIGHT in cfg.types && !have.hasWindDown) {
            val lateByDay = thisWeek.groupBy { it.day }.mapValues { (_, l) -> l.sumOf { it.lateMs } }
            val nights = lateByDay.count { it.value > 5 * MIN }
            val avgLate = (lateByDay.values.sum() / days / MIN).toInt()
            if (avgLate >= 20 * f && nights >= 2) {
                val top = byApp.values.map { it.first().label to it.sumOf { d -> d.lateMs } }
                    .filter { it.second > 0 }.sortedByDescending { it.second }.take(2).map { it.first }
                out += Insight(
                    key = "late", type = InsightType.LATE_NIGHT, tag = "Late nights",
                    title = "$avgLate min a night after 11 pm",
                    body = if (top.isNotEmpty()) "Mostly ${top.joinToString(" and ")}. Winding down earlier helps tomorrow start better." else "Winding down earlier helps tomorrow start better.",
                    actionLabel = "Wind down at 10:30", action = InsightAction.WindDown(22 * 60 + 30, 7 * 60),
                    weight = avgLate * 3.0,
                )
            }
        }

        if (InsightType.QUICK_CHECKS in cfg.types) {
            byApp.values.mapNotNull { list ->
                val first = list.first()
                val perDay = list.sumOf { it.quickChecks } / days
                if (perDay < 15 * f || first.pkg in have.bundledPkgs) return@mapNotNull null
                val afterNotif = list.sumOf { it.quickAfterNotif }
                val total = max(1, list.sumOf { it.quickChecks })
                val notifDriven = afterNotif * 2 >= total
                Insight(
                    key = "quick:${first.pkg}", type = InsightType.QUICK_CHECKS, tag = "Pickups",
                    title = "You check ${first.label} $perDay times a day",
                    body = if (notifDriven) "Most checks last under a minute and follow a notification."
                    else "Most checks last under a minute.",
                    actionLabel = if (notifDriven) "Bundle notifications" else "Set a limit",
                    action = if (notifDriven) InsightAction.Bundle(first.pkg)
                    else InsightAction.Limit(first.pkg, roundLimit(list.sumOf { it.fgMs } / days / MIN * 0.8)),
                    weight = perDay * 2.0, pkg = first.pkg,
                )
            }.let(out::addAll)
        }

        if (InsightType.SPIKES in cfg.types && lastWeek.isNotEmpty()) {
            val lastDays = daysIn(lastWeek)
            byApp.values.mapNotNull { list ->
                val first = list.first()
                if (first.category == Category.SCHOOL || first.pkg in have.limitPkgs) return@mapNotNull null
                val now = list.sumOf { it.fgMs } / days / MIN
                val before = (lastByApp[first.pkg]?.sumOf { it.fgMs } ?: 0L) / lastDays / MIN
                if (before < 10 || now < before * (1 + 0.3 * f) || now - before < 15 * f) return@mapNotNull null
                val pct = ((now - before) * 100 / before).toInt()
                val lim = roundLimit(before * 1.1)
                Insight(
                    key = "spike:${first.pkg}", type = InsightType.SPIKES, tag = "Spike",
                    title = "${first.label} is up $pct% this week",
                    body = "About ${fmtMin(now.toInt())} a day, up from ${fmtMin(before.toInt())} last week.",
                    actionLabel = "Set a ${fmtMin(lim)} limit", action = InsightAction.Limit(first.pkg, lim),
                    weight = (now - before) * 2.5, pkg = first.pkg,
                )
            }.let(out::addAll)
        }

        if (InsightType.WINS in cfg.types && lastWeek.isNotEmpty()) {
            val lastDays = daysIn(lastWeek)
            val nowTotal = thisWeek.sumOf { it.fgMs } / days / MIN
            val beforeTotal = lastWeek.sumOf { it.fgMs } / lastDays / MIN
            if (beforeTotal > 0 && nowTotal <= beforeTotal * 0.9) {
                val pct = ((beforeTotal - nowTotal) * 100 / beforeTotal).toInt()
                out += Insight(
                    key = "win:total", type = InsightType.WINS, tag = "Win",
                    title = "Screen time down $pct% from last week",
                    body = "That's about ${fmtMin((beforeTotal - nowTotal).toInt())} a day back for other things.",
                    actionLabel = null, action = InsightAction.None, weight = 5.0,
                )
            }
            val schoolNow = thisWeek.filter { it.category == Category.SCHOOL }.sumOf { it.fgMs } / days / MIN
            val schoolBefore = lastWeek.filter { it.category == Category.SCHOOL }.sumOf { it.fgMs } / lastDays / MIN
            if (schoolNow - schoolBefore >= 10) {
                val topSchool = thisWeek.filter { it.category == Category.SCHOOL }.groupBy { it.label }
                    .maxByOrNull { e -> e.value.sumOf { it.fgMs } }?.key
                out += Insight(
                    key = "win:school", type = InsightType.WINS, tag = "Win",
                    title = "School apps up ${schoolNow - schoolBefore} min a day",
                    body = if (topSchool != null) "$topSchool is leading the way. Nice work." else "Nice work.",
                    actionLabel = null, action = InsightAction.None, weight = 4.0,
                )
            }
        }

        val actions = out.filter { it.key !in have.dismissed && it.type != InsightType.WINS }.sortedByDescending { it.weight }
        val wins = out.filter { it.key !in have.dismissed && it.type == InsightType.WINS }.sortedByDescending { it.weight }
        return actions.take(cfg.maxCards) + wins.take(2)
    }

    fun roundLimit(min: Double): Int = max(15, ((min / 15).roundToInt()) * 15)

    /** 0–100. Higher = healthier balance. */
    fun score(week: List<AppDay>, pickupsPerDay: Int): Int {
        if (week.isEmpty()) return 100
        val days = daysIn(week)
        val distractingH = week.filter { it.category.distracting }.sumOf { it.fgMs } / days / 3_600_000.0
        val lateMin = week.sumOf { it.lateMs } / days / MIN.toDouble()
        val longSessions = week.groupBy { it.pkg }.values.count { l ->
            val s = l.sumOf { it.sessions }; s >= 5 && l.sumOf { it.fgMs } / s >= 25 * MIN
        }
        val total = week.sumOf { it.fgMs }.toDouble().coerceAtLeast(1.0)
        val schoolShare = week.filter { it.category == Category.SCHOOL }.sumOf { it.fgMs } / total
        var sc = 100.0
        sc -= min(40.0, max(0.0, distractingH - 1.0) * 12)
        sc -= min(20.0, lateMin / 3)
        sc -= min(15.0, max(0, pickupsPerDay - 50) * 0.3)
        sc -= min(15.0, longSessions * 4.0)
        sc += min(10.0, schoolShare * 30)
        return sc.roundToInt().coerceIn(0, 100)
    }

    fun balance(thisWeek: List<AppDay>, lastWeek: List<AppDay>, pickupsNow: Int, pickupsBefore: Int): BalanceScore {
        val s = score(thisWeek, pickupsNow)
        val prev = if (lastWeek.isEmpty()) s else score(lastWeek, pickupsBefore)
        val d = s - prev
        val days = daysIn(thisWeek)
        val lastDays = daysIn(lastWeek)
        val mover = thisWeek.groupBy { it.pkg }.mapNotNull { (pkg, l) ->
            val now = l.sumOf { it.fgMs } / days
            val before = lastWeek.filter { it.pkg == pkg }.sumOf { it.fgMs } / lastDays
            if (before < 10 * MIN) null else Triple(l.first().label, now, before)
        }.minByOrNull { (_, now, before) -> now.toDouble() / before }
        val trend = when {
            lastWeek.isEmpty() -> "Your first week with Ebb."
            d > 0 -> "Up $d from last week."
            d < 0 -> "Down ${-d} from last week."
            else -> "Same as last week."
        }
        val moverNote = mover?.let { (label, now, before) ->
            val pct = ((before - now) * 100 / before).toInt()
            if (pct >= 10) " $label down $pct%." else null
        } ?: ""
        return BalanceScore(s, d, trend + moverNote)
    }
}
