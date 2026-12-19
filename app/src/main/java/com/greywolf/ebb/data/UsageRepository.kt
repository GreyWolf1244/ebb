package com.greywolf.ebb.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import com.greywolf.ebb.core.AppDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

data class Segment(val pkg: String, val start: Long, val end: Long) { val len get() = end - start }

data class AppAgg(
    val pkg: String,
    val fgMs: Long,
    val sessions: List<Long>,
    val sessionStarts: List<Long>,
    val longestMs: Long,
    val lateMs: Long,
    val quickChecks: Int,
    val quickAfterNotif: Int,
    val notifications: Int,
    val hourly: LongArray,
)

data class DayData(
    val day: Int,
    val start: Long,
    val end: Long,
    val apps: Map<String, AppAgg>,
    val hourlyMs: LongArray,
    val pickups: Int,
    val firstPickupAt: Long?,
    val notifications: Int,
) {
    val totalMs get() = apps.values.sumOf { it.fgMs }
}

/** Reads UsageEvents and turns them into per-app, per-day numbers. */
class UsageRepository(private val ctx: Context) {
    private val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    private val info = AppInfo.get(ctx)
    private val db = EbbDb.get(ctx)
    val zone: ZoneId get() = ZoneId.systemDefault()

    fun hasUsageAccess(): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun dayOf(ms: Long, dayStartHour: Int): Int =
        Instant.ofEpochMilli(ms - dayStartHour * 3_600_000L).atZone(zone).toLocalDate().toEpochDay().toInt()

    fun bounds(day: Int, dayStartHour: Int): Pair<Long, Long> {
        val d = LocalDate.ofEpochDay(day.toLong())
        val s = d.atTime(dayStartHour, 0).atZone(zone).toInstant().toEpochMilli()
        val e = d.plusDays(1).atTime(dayStartHour, 0).atZone(zone).toInstant().toEpochMilli()
        return s to e
    }

    class Raw(val segments: List<Segment>, val unlocks: List<Long>, val screenOns: List<Long>)

    /** Foreground segments between [from, to], clipped. */
    fun raw(from: Long, to: Long): Raw {
        val now = System.currentTimeMillis()
        val end = min(to, now)
        val segs = ArrayList<Segment>()
        val unlocks = ArrayList<Long>()
        val screenOns = ArrayList<Long>()
        if (end <= from) return Raw(segs, unlocks, screenOns)
        val ev = usm.queryEvents(from - 3 * 3_600_000L, end) ?: return Raw(segs, unlocks, screenOns)
        val e = UsageEvents.Event()
        var cur: String? = null
        var curStart = 0L
        fun close(t: Long) {
            val p = cur ?: return
            val s = max(curStart, from); val en = min(t, end)
            if (en > s) segs += Segment(p, s, en)
            cur = null
        }
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            val t = e.timeStamp
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> if (cur != e.packageName) { close(t); cur = e.packageName; curStart = t }
                UsageEvents.Event.ACTIVITY_PAUSED -> if (cur == e.packageName) close(t)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN, 26 /* DEVICE_SHUTDOWN */ -> close(t)
                UsageEvents.Event.KEYGUARD_HIDDEN -> if (t in from until end) unlocks += t
                UsageEvents.Event.SCREEN_INTERACTIVE -> if (t in from until end) screenOns += t
            }
        }
        close(end)
        return Raw(segs, unlocks, screenOns)
    }

    /** Package currently in the foreground according to recent events (null if screen off / unknown). */
    fun currentForeground(lookbackMs: Long = 60 * 60_000L): String? {
        val now = System.currentTimeMillis()
        val ev = usm.queryEvents(now - lookbackMs, now) ?: return null
        val e = UsageEvents.Event()
        var cur: String? = null
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> cur = e.packageName
                UsageEvents.Event.ACTIVITY_PAUSED -> if (cur == e.packageName) cur = null
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN -> cur = null
            }
        }
        return cur
    }

    private fun hourOf(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).hour

    /** Split [s, e) across clock hours. */
    private inline fun eachHour(s: Long, e: Long, f: (hour: Int, ms: Long) -> Unit) {
        var t = s
        while (t < e) {
            val z = Instant.ofEpochMilli(t).atZone(zone)
            val next = z.withMinute(0).withSecond(0).withNano(0).plusHours(1).toInstant().toEpochMilli()
            val stop = min(e, next)
            f(z.hour, stop - t)
            t = stop
        }
    }

    suspend fun computeDay(day: Int, s: Settings, ignored: Set<String>): DayData {
        val (from, to) = bounds(day, s.dayStartHour)
        val raw = raw(from, to)
        val notifs = runCatching { db.usage().notifs(from, to) }.getOrDefault(emptyList())
        val notifsByPkg = notifs.groupBy { it.pkg }
        val segs = raw.segments.filter { !info.isInfra(it.pkg) && it.pkg !in ignored }
        val apps = HashMap<String, AppAgg>()
        val hourly = LongArray(24)
        segs.groupBy { it.pkg }.forEach { (pkg, list) ->
            val sorted = list.sortedBy { it.start }
            val sessions = ArrayList<Long>(); val starts = ArrayList<Long>()
            var ss = sorted.first().start; var se = sorted.first().end
            for (seg in sorted.drop(1)) {
                if (seg.start - se < 15_000) se = max(se, seg.end) else { sessions += se - ss; starts += ss; ss = seg.start; se = seg.end }
            }
            sessions += se - ss; starts += ss
            val h = LongArray(24)
            var late = 0L
            for (seg in sorted) eachHour(seg.start, seg.end) { hr, ms -> h[hr] += ms; hourly[hr] += ms; if (hr >= 23 || hr < 4) late += ms }
            val nTimes = notifsByPkg[pkg]?.map { it.ts }?.sorted() ?: emptyList()
            var quick = 0; var quickN = 0
            sessions.forEachIndexed { i, len ->
                if (len < 60_000) {
                    quick++
                    val st = starts[i]
                    if (nTimes.any { it in (st - 120_000)..st }) quickN++
                }
            }
            apps[pkg] = AppAgg(pkg, sorted.sumOf { it.len }, sessions, starts, sessions.maxOrNull() ?: 0, late, quick, quickN, nTimes.size, h)
        }
        // apps that only sent notifications
        notifsByPkg.forEach { (pkg, l) ->
            if (pkg !in apps && !info.isInfra(pkg) && pkg !in ignored) apps[pkg] = AppAgg(pkg, 0, emptyList(), emptyList(), 0, 0, 0, 0, l.size, LongArray(24))
        }
        val pickSrc = if (s.pickupMode == "SCREEN_ON" || raw.unlocks.isEmpty()) raw.screenOns else raw.unlocks
        val picks = ArrayList<Long>()
        for (t in pickSrc.sorted()) if (picks.isEmpty() || t - picks.last() > 5_000) picks += t
        return DayData(day, from, to, apps, hourly, picks.size, picks.firstOrNull(), notifs.count { !info.isInfra(it.pkg) && it.pkg !in ignored })
    }

    /** Totals-only fallback for days whose events Android no longer keeps. */
    fun statsOnlyDay(day: Int, s: Settings, ignored: Set<String>): DayData {
        val (from, to) = bounds(day, s.dayStartHour)
        val stats = runCatching { usm.queryAndAggregateUsageStats(from, to) }.getOrDefault(emptyMap())
        val apps = stats.values.filter { it.totalTimeInForeground > 0 && !info.isInfra(it.packageName) && it.packageName !in ignored }
            .associate { it.packageName to AppAgg(it.packageName, it.totalTimeInForeground, emptyList(), emptyList(), 0, 0, 0, 0, 0, LongArray(24)) }
        return DayData(day, from, to, apps, LongArray(24), 0, null, 0)
    }

    suspend fun persist(d: DayData, complete: Boolean) {
        db.usage().clearDay(d.day)
        db.usage().upsertApps(d.apps.values.map {
            DayAppUsage(d.day, it.pkg, it.fgMs, it.sessions.size, it.longestMs, it.lateMs, it.quickChecks, it.quickAfterNotif, it.notifications)
        })
        db.usage().upsertSummary(
            DaySummary(d.day, d.totalMs, d.pickups, d.firstPickupAt?.let { minuteOfDay(it) } ?: -1, d.notifications,
                d.hourlyMs.joinToString(",") { (it / 60_000).toString() }, complete)
        )
    }

    fun minuteOfDay(ms: Long): Int = Instant.ofEpochMilli(ms).atZone(zone).let { it.hour * 60 + it.minute }

    /** Ensures DB rollups exist for [fromDay, toDay) (past days only). */
    suspend fun rollup(fromDay: Int, toDay: Int, s: Settings, ignored: Set<String>) {
        val have = db.usage().summaries(fromDay, toDay - 1).filter { it.complete }.map { it.day }.toSet()
        for (d in fromDay until toDay) {
            if (d in have) continue
            var data = computeDay(d, s, ignored)
            if (data.apps.isEmpty()) data = statsOnlyDay(d, s, ignored)
            persist(data, complete = true)
        }
    }

    fun toAppDays(d: DayData): List<AppDay> = d.apps.values.filter { it.fgMs > 0 || it.notifications > 0 }.map {
        AppDay(it.pkg, info.label(it.pkg), info.category(it.pkg), d.day, it.fgMs, it.sessions.size, it.longestMs, it.lateMs, it.quickChecks, it.quickAfterNotif, it.notifications)
    }

    fun toAppDays(rows: List<DayAppUsage>): List<AppDay> = rows.map {
        AppDay(it.pkg, info.label(it.pkg), info.category(it.pkg), it.day, it.fgMs, it.sessions, it.longestMs, it.lateMs, it.quickChecks, it.quickAfterNotif, it.notifications)
    }
}
