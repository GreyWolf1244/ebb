package com.greywolf.ebb.ui

import android.app.Application
import android.content.ComponentName
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.greywolf.ebb.core.*
import com.greywolf.ebb.data.*
import com.greywolf.ebb.service.EbbAccessibilityService
import com.greywolf.ebb.service.EnforcerService
import com.greywolf.ebb.service.RuleStates
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Snack(val text: String, val openNotifAccess: Boolean = false)

class EbbViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app
    val prefs = Prefs.get(app)
    private val db = EbbDb.get(app)
    private val repo = UsageRepository(app)
    val info = AppInfo.get(app)

    val settings = prefs.settings
    val focus = prefs.focus
    val perms = MutableStateFlow(PermState())
    val rules = db.control().rulesFlow().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val appPrefs = db.control().prefsFlow().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val schedules = db.control().schedulesFlow().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val presets = db.control().presetsFlow().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val dismissed = db.control().dismissedFlow().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val today = MutableStateFlow(TodayUi())
    val trends = MutableStateFlow(TrendsUi())
    val snacks = MutableSharedFlow<Snack>(extraBufferCapacity = 4)
    val installed = MutableStateFlow<List<InstalledApp>>(emptyList())

    private val week = MutableStateFlow<List<AppDay>>(emptyList())
    private val lastWeek = MutableStateFlow<List<AppDay>>(emptyList())
    private val pickupsAvg = MutableStateFlow(0 to 0)
    @Volatile private var todayData: DayData? = null
    @Volatile private var todayIdx = 0
    private var refreshJob: Job? = null
    val tick = MutableStateFlow(0)

    val insights: StateFlow<InsightsUi> = combine(week, lastWeek, settings, appPrefs, combine(rules, schedules, dismissed, pickupsAvg) { a, b, c, d -> listOf(a, b, c, d) }) { w, lw, s, ap, rest ->
        @Suppress("UNCHECKED_CAST") val rl = rest[0] as List<LockRule>
        @Suppress("UNCHECKED_CAST") val sc = rest[1] as List<Schedule>
        @Suppress("UNCHECKED_CAST") val dm = rest[2] as List<Dismissed>
        @Suppress("UNCHECKED_CAST") val pk = rest[3] as Pair<Int, Int>
        val now = System.currentTimeMillis()
        val have = ExistingSetup(
            nudgePkgs = ap.filter { it.nudgeEnabled }.map { it.pkg }.toSet(),
            limitPkgs = rl.filter { !it.origin.startsWith("pending") }.map { it.pkg }.toSet(),
            bundledPkgs = ap.filter { it.bundled }.map { it.pkg }.toSet(),
            hasWindDown = sc.any { it.enabled && it.untilMin < it.fromMin },
            dismissed = dm.filter { it.until > now }.map { it.key }.toSet(),
        )
        InsightsUi(InsightsEngine.balance(w, lw, pk.first, pk.second), InsightsEngine.generate(w, lw, s.insightConfig, have), w.isNotEmpty())
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, InsightsUi())

    val limits: StateFlow<LimitsUi> = combine(rules, schedules, presets, settings, combine(focus, perms, today, installed) { a, b, c, d -> listOf(a, b, c, d) }) { rl, sc, pr, s, rest ->
        val f = rest[0] as FocusState; val pm = rest[1] as PermState
        @Suppress("UNCHECKED_CAST") val inst = rest[3] as List<InstalledApp>
        val used = todayData?.apps ?: emptyMap()
        val active = rl.filter { !it.origin.startsWith("pending") }
        val timers = active.filter { it.style == LockStyle.PAUSE || it.whenMode == WhenMode.OVER_LIMIT }.distinctBy { it.pkg to it.style }.map {
            TimerUi(it.pkg, info.label(it.pkg), used[it.pkg]?.fgMs ?: 0, it.limitMin, it.style, it.id, it.enabled)
        }
        val others = active.filter { it.style != LockStyle.PAUSE && it.whenMode != WhenMode.OVER_LIMIT }.map {
            TimerUi(it.pkg, info.label(it.pkg), used[it.pkg]?.fgMs ?: 0, it.limitMin, it.style, it.id, it.enabled)
        }
        val preset = pr.firstOrNull { it.id == s.selectedPresetId } ?: pr.firstOrNull()
        val pausedCount = preset?.let { p -> if (p.mode == "SELECTED") csv(p.pausedPkgs).size else (inst.size - csv(p.allowedPkgs).size).coerceAtLeast(0) }
            ?: defaultFocusApps(inst).size
        LimitsUi(preset, pr, s.lastFocusMinutes, pausedCount, timers, others, sc, f, Build.VERSION.SDK_INT < 29 || pm.overlay || pm.accessibility)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LimitsUi())

    init {
        viewModelScope.launch { appPrefs.collect { l -> info.overrides = l.mapNotNull { p -> p.category?.let { c -> Category.entries.firstOrNull { it.name == c }?.let { p.pkg to it } } }.toMap() } }
        viewModelScope.launch(Dispatchers.IO) { installed.value = info.launchableApps() }
        viewModelScope.launch { while (true) { delay(1000); tick.value++ } }
    }

    private fun csv(s: String) = s.split(",").filter { it.isNotBlank() }.toSet()

    fun defaultFocusApps(inst: List<InstalledApp>) = inst.filter { it.category.distracting }.map { it.pkg }

    // ---------------- permissions & lifecycle ----------------
    fun refreshPerms() {
        val overlay = Build.VERSION.SDK_INT < 23 || AndroidSettings.canDrawOverlays(ctx)
        val notif = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)
        val a11yName = ComponentName(ctx, EbbAccessibilityService::class.java).flattenToString()
        val a11y = (AndroidSettings.Secure.getString(ctx.contentResolver, AndroidSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").split(':').any { it.equals(a11yName, true) }
        perms.value = PermState(repo.hasUsageAccess(), notif, overlay, a11y, NotificationManagerCompat.from(ctx).areNotificationsEnabled())
    }

    fun onResume() {
        refreshPerms()
        RuleStates.init(ctx)
        if (settings.value.onboarded && perms.value.usage) EnforcerService.start(ctx)
        refresh()
    }

    fun finishOnboarding() {
        prefs.update { it.copy(onboarded = true) }
        if (presets.value.isEmpty()) viewModelScope.launch(Dispatchers.IO) {
            val inst = info.launchableApps()
            db.control().upsertPreset(FocusPreset(name = "Focus session", minutes = 45, pausedPkgs = defaultFocusApps(inst).joinToString(",")))
        }
        onResume()
    }

    // ---------------- data ----------------
    private fun ignoredSet() = appPrefs.value.filter { it.ignored }.map { it.pkg }.toSet()

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch(Dispatchers.IO) {
            val s = settings.value
            if (!repo.hasUsageAccess()) { today.value = TodayUi(dateLabel = dateLabel(), loading = false); return@launch }
            val now = System.currentTimeMillis()
            val ti = repo.dayOf(now, s.dayStartHour); todayIdx = ti
            val ign = ignoredSet()
            val td = repo.computeDay(ti, s, ign); todayData = td
            runCatching { repo.persist(td, complete = false) }
            publishToday(td, s)
            repo.rollup(ti - 14, ti, s, ign)
            loadWeeks(ti, td)
            publishToday(td, s)
            publishTrends(trends.value.period)
            repo.rollup(ti - 31, ti - 14, s, ign)
            publishTrends(trends.value.period)
        }
    }

    private fun dateLabel(): String = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))

    private suspend fun loadWeeks(ti: Int, td: DayData) {
        val w = repo.toAppDays(db.usage().apps(ti - 6, ti - 1)) + repo.toAppDays(td)
        val lw = repo.toAppDays(db.usage().apps(ti - 13, ti - 7))
        val sNow = db.usage().summaries(ti - 6, ti - 1).map { it.pickups } + td.pickups
        val sBefore = db.usage().summaries(ti - 13, ti - 7).map { it.pickups }
        pickupsAvg.value = (if (sNow.isEmpty()) 0 else sNow.average().toInt()) to (if (sBefore.isEmpty()) 0 else sBefore.average().toInt())
        week.value = w; lastWeek.value = lw
    }

    private suspend fun publishToday(td: DayData, s: Settings) {
        val prev = db.usage().summaries(todayIdx - 7, todayIdx - 1).filter { it.totalMs > 0 }
        val avg = if (prev.isEmpty()) 0L else prev.sumOf { it.totalMs } / prev.size
        val slices = td.apps.values.groupBy { info.category(it.pkg) }.map { (c, l) -> CatSlice(c, l.sumOf { it.fgMs }, catName(c, s)) }
            .filter { it.ms > 0 }.sortedByDescending { it.ms }
        val ordered = slices.filter { it.category != Category.OTHER } + slices.filter { it.category == Category.OTHER }
        val top = td.apps.values.filter { it.fgMs > 0 }.sortedByDescending { it.fgMs }.map {
            AppUsageUi(it.pkg, info.label(it.pkg), info.category(it.pkg), it.fgMs, it.sessions.size, it.notifications)
        }
        val fp = td.firstPickupAt?.let { Fmt.clockShort(repo.minuteOfDay(it)) } ?: "—"
        today.value = TodayUi(dateLabel(), td.totalMs, avg, ordered, td.pickups, fp, td.notifications, perms.value.notifications || td.notifications > 0, top, false)
    }

    private fun catName(c: Category, s: Settings) = if (c == Category.CUSTOM) s.customCategoryName else c.label

    fun setPeriod(p: Period) {
        trends.value = trends.value.copy(period = p)
        viewModelScope.launch(Dispatchers.IO) { publishTrends(p) }
    }

    private suspend fun publishTrends(p: Period) {
        val s = settings.value
        val ti = todayIdx
        val td = todayData ?: return
        val z = repo.zone
        fun date(d: Int) = LocalDate.ofEpochDay(d.toLong())
        val todaySum = DaySummary(ti, td.totalMs, td.pickups, -1, td.notifications, td.hourlyMs.joinToString(",") { (it / 60_000).toString() }, false)
        val todayRows = td.apps.values.map { DayAppUsage(ti, it.pkg, it.fgMs, it.sessions.size, it.longestMs, it.lateMs, it.quickChecks, it.quickAfterNotif, it.notifications) }
        val span = when (p) { Period.WEEK -> 7; Period.MONTH -> 30; Period.YEAR -> 365 }
        val from = ti - span + 1
        val sums = (db.usage().summaries(from, ti - 1) + todaySum).associateBy { it.day }
        val prevSums = db.usage().summaries(from - span, from - 1).filter { it.totalMs > 0 }
        val rows = db.usage().apps(from, ti - 1) + todayRows
        val withData = sums.values.filter { it.totalMs > 0 }
        val avg = if (withData.isEmpty()) 0L else withData.sumOf { it.totalMs } / withData.size
        val prevAvg = if (prevSums.isEmpty()) 0L else prevSums.sumOf { it.totalMs } / prevSums.size
        val delta = if (prevAvg > 0 && avg > 0) (((avg - prevAvg) * 100) / prevAvg).toInt() else null
        val bars: List<Pair<String, Long>>
        val hi: Int
        when (p) {
            Period.WEEK -> {
                bars = (from..ti).map { d -> date(d).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()) to (sums[d]?.totalMs ?: 0L) }
                hi = bars.lastIndex
            }
            Period.MONTH -> {
                bars = (from..ti).mapIndexed { i, d -> (if ((ti - d) % 7 == 0) date(d).dayOfMonth.toString() else "") to (sums[d]?.totalMs ?: 0L) }
                hi = bars.lastIndex
            }
            Period.YEAR -> {
                val cur = YearMonth.from(date(ti))
                bars = (11 downTo 0).map { k ->
                    val ym = cur.minusMonths(k.toLong())
                    val days = sums.values.filter { YearMonth.from(date(it.day)) == ym && it.totalMs > 0 }
                    ym.month.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault()) to (if (days.isEmpty()) 0L else days.sumOf { it.totalMs } / days.size)
                }
                hi = 11
            }
        }
        val nDays = withData.size.coerceAtLeast(1)
        val slices = rows.groupBy { info.category(it.pkg) }.map { (c, l) -> CatSlice(c, l.sumOf { it.fgMs } / nDays, catName(c, s)) }
            .filter { it.ms > 0 }.sortedByDescending { it.ms }.let { l -> l.filter { it.category != Category.OTHER } + l.filter { it.category == Category.OTHER } }
        // Heatmap: 7 rows × 12 two-hour blocks. Week → each day; Month/Year → average by weekday.
        fun hourly(sm: DaySummary) = sm.hourly.split(",").mapNotNull { it.toLongOrNull() }.let { if (it.size == 24) it else List(24) { 0L } }
        val grid: List<FloatArray>
        val hourTotals = LongArray(24)
        if (p == Period.WEEK) {
            grid = (from..ti).map { d -> val h = sums[d]?.let(::hourly) ?: List(24) { 0L }; h.forEachIndexed { i, v -> hourTotals[i] += v }; FloatArray(12) { (h[it * 2] + h[it * 2 + 1]).toFloat() } }
        } else {
            val byDow = withData.groupBy { date(it.day).dayOfWeek.value }
            grid = (1..7).map { dow ->
                val l = byDow[dow].orEmpty()
                val acc = FloatArray(12)
                l.forEach { sm -> val h = hourly(sm); h.forEachIndexed { i, v -> hourTotals[i] += v }; for (b in 0 until 12) acc[b] += (h[b * 2] + h[b * 2 + 1]).toFloat() }
                if (l.isNotEmpty()) for (b in 0 until 12) acc[b] /= l.size
                acc
            }
        }
        val mx = grid.maxOfOrNull { r -> r.maxOrNull() ?: 0f }?.coerceAtLeast(1f) ?: 1f
        val norm = grid.map { r -> FloatArray(r.size) { r[it] / mx } }
        val peakH = hourTotals.indices.maxByOrNull { hourTotals[it] }?.takeIf { hourTotals[it] > 0 }
        val fmt = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
        val range = when (p) {
            Period.YEAR -> "${YearMonth.from(date(ti)).minusMonths(11).format(DateTimeFormatter.ofPattern("MMM yyyy"))} – ${YearMonth.from(date(ti)).format(DateTimeFormatter.ofPattern("MMM yyyy"))}"
            else -> {
                val a = date(from); val b = date(ti)
                if (a.month == b.month) "${a.format(fmt)} – ${b.dayOfMonth}" else "${a.format(fmt)} – ${b.format(fmt)}"
            }
        }
        z.id
        trends.value = TrendsUi(p, range, avg, delta, bars, hi, slices, norm, peakH?.let { Fmt.hourRange(it) })
    }

    suspend fun appDetail(pkg: String): AppDetailUi = withContext(Dispatchers.IO) {
        val ti = todayIdx
        val td = todayData
        val rows = db.usage().apps(ti - 6, ti - 1).filter { it.pkg == pkg }
        val t = td?.apps?.get(pkg)
        val days = (ti - 6..ti).map { d ->
            val label = LocalDate.ofEpochDay(d.toLong()).dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.getDefault())
            label to (if (d == ti) t?.fgMs ?: 0L else rows.firstOrNull { it.day == d }?.fgMs ?: 0L)
        }
        val totalMs = rows.sumOf { it.fgMs } + (t?.fgMs ?: 0)
        val sessions = rows.sumOf { it.sessions } + (t?.sessions?.size ?: 0)
        val prevDays = rows.filter { it.fgMs > 0 }
        val prevAvg = if (prevDays.isEmpty()) 0L else prevDays.sumOf { it.fgMs } / prevDays.size
        val p = db.control().pref(pkg)
        val rl = db.control().rules().filter { it.pkg == pkg && !it.origin.startsWith("pending") }
        val dl = rl.firstOrNull { it.origin == "daily_limit" }
        AppDetailUi(
            pkg, info.label(pkg), info.category(pkg), t?.fgMs ?: 0, if (prevAvg > 0) (((t?.fgMs ?: 0) - prevAvg) / 60_000).toInt() else 0, days,
            if (sessions > 0) totalMs / sessions else 0, maxOf(rows.maxOfOrNull { it.longestMs } ?: 0, t?.longestMs ?: 0),
            t?.notifications ?: 0, t?.sessions?.size ?: 0, dl?.enabled == true, dl?.limitMin ?: 60,
            p?.nudgeEnabled == true, p?.nudgeMin ?: 20, p?.bundled == true, rl,
        )
    }

    fun allApps(): List<AppUsageUi> {
        val used = todayData?.apps ?: emptyMap()
        val inst = installed.value.associateBy { it.pkg }
        val usedList = used.values.filter { it.fgMs > 0 }.sortedByDescending { it.fgMs }.map { AppUsageUi(it.pkg, info.label(it.pkg), info.category(it.pkg), it.fgMs, it.sessions.size, it.notifications) }
        val rest = inst.values.filter { it.pkg !in used || used[it.pkg]!!.fgMs == 0L }.map { AppUsageUi(it.pkg, it.label, info.category(it.pkg), 0) }
        return usedList + rest
    }

    fun topInstalledForSorting(): List<InstalledApp> {
        val w = week.value.groupBy { it.pkg }.mapValues { e -> e.value.sumOf { it.fgMs } }
        val inst = installed.value
        return inst.sortedByDescending { w[it.pkg] ?: 0 }.take(30).map { it.copy(category = info.systemCategory(it.pkg)) }
    }

    // ---------------- actions ----------------
    private suspend fun pref(pkg: String) = db.control().pref(pkg) ?: AppPrefs(pkg)

    private var limitJob: Job? = null
    fun setDailyLimit(pkg: String, on: Boolean, min: Int) {
        limitJob?.cancel()
        limitJob = viewModelScope.launch(Dispatchers.IO) {
            delay(250)
            val existing = db.control().rules().firstOrNull { it.pkg == pkg && it.origin == "daily_limit" }
            val r = (existing ?: LockRule(pkg = pkg, style = LockStyle.PAUSE, extraCap = 2, extraMin = 1, createdAt = System.currentTimeMillis(), origin = "daily_limit"))
                .copy(enabled = on, limitMin = min)
            db.control().upsertRule(r)
        }
    }

    fun setNudge(pkg: String, on: Boolean, min: Int) = viewModelScope.launch(Dispatchers.IO) { db.control().upsertPref(pref(pkg).copy(nudgeEnabled = on, nudgeMin = min)) }
    fun setBundle(pkg: String, on: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        db.control().upsertPref(pref(pkg).copy(bundled = on))
        if (on && !perms.value.notifications) snacks.emit(Snack("Bundling needs notification access.", openNotifAccess = true))
    }
    fun setCategory(pkg: String, c: Category) = viewModelScope.launch(Dispatchers.IO) { db.control().upsertPref(pref(pkg).copy(category = c.name)); info.overrides = info.overrides + (pkg to c); refresh() }
    fun ignore(pkg: String) = viewModelScope.launch(Dispatchers.IO) { db.control().upsertPref(pref(pkg).copy(ignored = true)); snacks.emit(Snack("${info.label(pkg)} won't be tracked. Undo in Tracking setup.")); refresh() }

    fun applyInsight(i: Insight) = viewModelScope.launch(Dispatchers.IO) {
        when (val a = i.action) {
            is InsightAction.Nudge -> { db.control().upsertPref(pref(a.pkg).copy(nudgeEnabled = true, nudgeMin = a.minutes)); snacks.emit(Snack("Nudge set: ${info.label(a.pkg)} at ${a.minutes} min")) }
            is InsightAction.WindDown -> {
                db.control().upsertSchedule(Schedule(name = "Wind down", days = Days.ALL, fromMin = a.fromMin, untilMin = a.untilMin, categories = "VIDEO,SOCIAL,GAMES", icon = "moon"))
                snacks.emit(Snack("Wind down is on from ${Fmt.clock(a.fromMin)}"))
            }
            is InsightAction.Bundle -> {
                db.control().upsertPref(pref(a.pkg).copy(bundled = true))
                snacks.emit(if (perms.value.notifications) Snack("${info.label(a.pkg)} notifications now arrive once an hour") else Snack("Bundling needs notification access.", openNotifAccess = true))
            }
            is InsightAction.Limit -> {
                val existing = db.control().rules().firstOrNull { it.pkg == a.pkg && it.origin == "daily_limit" }
                db.control().upsertRule((existing ?: LockRule(pkg = a.pkg, style = LockStyle.PAUSE, extraCap = 2, createdAt = System.currentTimeMillis(), origin = "daily_limit")).copy(enabled = true, limitMin = a.minutes))
                snacks.emit(Snack("${info.label(a.pkg)} limit set to ${Fmt.minutes(a.minutes)} a day"))
            }
            InsightAction.None -> {}
        }
        ensureService()
    }

    fun dismissInsight(i: Insight) = viewModelScope.launch(Dispatchers.IO) { db.control().dismiss(Dismissed(i.key, System.currentTimeMillis() + 7 * 86_400_000L)) }

    private fun ensureService() { if (perms.value.usage) EnforcerService.start(ctx) }

    fun nextDayStart(): Long {
        val s = settings.value
        return repo.bounds(repo.dayOf(System.currentTimeMillis(), s.dayStartHour), s.dayStartHour).second
    }

    /** Returns a message to show. Rules with "changes take effect tomorrow" queue the edit. */
    suspend fun saveRule(r: LockRule): String = withContext(Dispatchers.IO) {
        val old = if (r.id != 0L) db.control().rule(r.id) else null
        if (old != null && old.noEdit && old.enabled) {
            db.control().upsertRule(r.copy(id = 0, origin = "pending:${old.id}", enabled = false, lockedUntil = nextDayStart()))
            "Saved. Changes take effect tomorrow."
        } else {
            db.control().upsertRule(if (old == null) r.copy(createdAt = System.currentTimeMillis()) else r)
            ensureService()
            if (old == null) "Lock is on for ${info.label(r.pkg)}" else "Lock updated"
        }
    }

    suspend fun deleteRule(r: LockRule): String = withContext(Dispatchers.IO) {
        if (r.noEdit && r.enabled) {
            db.control().upsertRule(r.copy(id = 0, origin = "pending-delete:${r.id}", enabled = false, lockedUntil = nextDayStart()))
            "This lock comes off tomorrow."
        } else { db.control().deleteRule(r); RuleStates.remove(r.id); "Lock removed" }
    }

    suspend fun rule(id: Long) = withContext(Dispatchers.IO) { db.control().rule(id) }

    /** Plain-language estimate of what a lock would have done last week. */
    suspend fun estimate(r: LockRule): String? = withContext(Dispatchers.IO) {
        if (!repo.hasUsageAccess()) return@withContext null
        val s = settings.value
        val ti = todayIdx
        val (from, _) = repo.bounds(ti - 7, s.dayStartHour)
        val (to, _) = repo.bounds(ti, s.dayStartHour)
        val segs = repo.raw(from, to).segments.filter { it.pkg == r.pkg }
        if (segs.isEmpty()) return@withContext "No use of ${info.label(r.pkg)} last week, so nothing to cut yet."
        val z = repo.zone
        fun inWin(t: Long): Boolean { val zt = Instant.ofEpochMilli(t).atZone(z); return LockEngine.inWindow(r.days, r.fromMin, r.untilMin, zt.dayOfWeek.value, zt.hour * 60 + zt.minute) }
        val perDay = segs.groupBy { repo.dayOf(it.start, s.dayStartHour) }.mapValues { e -> e.value.sumOf { it.len } }
        val winPerDay = segs.filter { inWin(it.start) }.groupBy { repo.dayOf(it.start, s.dayStartHour) }.mapValues { e -> e.value.sumOf { it.len } }
        val min = 60_000L
        when (r.style) {
            LockStyle.BREATHER -> {
                val relevant = if (r.whenMode == WhenMode.SCHEDULE) segs.filter { inWin(it.start) } else segs
                val breaks = relevant.sumOf { (it.len / (r.sessionMin * min)).toInt() }
                val perDayBreaks = breaks / 7.0
                if (breaks == 0) "Your sessions last week stayed under ${Fmt.minutes(r.sessionMin)}, so this wouldn't have kicked in."
                else "Based on your usage, this would have given you about **${"%.1f".format(perDayBreaks).removeSuffix(".0")} breaks a day** last week."
            }
            LockStyle.PAUSE -> {
                val src = if (r.whenMode == WhenMode.SCHEDULE) winPerDay else perDay
                val cut = src.values.sumOf { (it - (r.limitMin + r.extraCap * r.extraMin) * min).coerceAtLeast(0) } / 7 / min
                if (cut <= 0) "You stayed under ${Fmt.minutes(r.limitMin)} every day last week. This is a safety net."
                else "Based on your usage, this would have cut about **${Fmt.minutes(cut.toInt())} a day** last week."
            }
            LockStyle.HARD -> {
                val cut = when (r.whenMode) {
                    WhenMode.ALWAYS -> perDay.values.sum() / 7 / min
                    WhenMode.SCHEDULE -> winPerDay.values.sum() / 7 / min
                    WhenMode.OVER_LIMIT -> perDay.values.sumOf { (it - r.limitMin * min).coerceAtLeast(0) } / 7 / min
                }
                if (cut <= 0) "This wouldn't have changed anything last week." else "Based on your usage, this would have cut about **${Fmt.minutes(cut.toInt())} a day** last week."
            }
        }
    }

    fun saveSettings(f: (Settings) -> Settings) = prefs.update(f)

    fun saveTracking(s: Settings, ignored: Set<String>, overrides: Map<String, Category>) = viewModelScope.launch(Dispatchers.IO) {
        prefs.update { s }
        val current = db.control().prefs().associateBy { it.pkg }
        val all = ignored + current.filter { it.value.ignored }.keys + overrides.keys
        for (pkg in all) {
            val p = current[pkg] ?: AppPrefs(pkg)
            db.control().upsertPref(p.copy(ignored = pkg in ignored, category = overrides[pkg]?.name ?: p.category))
        }
        info.overrides = info.overrides + overrides
        db.usage().invalidateFrom(todayIdx - 31)
        snacks.emit(Snack("Tracking updated"))
        refresh()
    }

    fun savePreset(p: FocusPreset) = viewModelScope.launch(Dispatchers.IO) {
        val id = db.control().upsertPreset(p)
        val newId = if (p.id == 0L) id else p.id
        prefs.update { it.copy(selectedPresetId = newId, lastFocusMinutes = p.minutes) }
    }
    fun deletePreset(p: FocusPreset) = viewModelScope.launch(Dispatchers.IO) { db.control().deletePreset(p) }
    fun selectPreset(id: Long) = prefs.update { it.copy(selectedPresetId = id) }
    suspend fun preset(id: Long) = withContext(Dispatchers.IO) { db.control().preset(id) }

    fun saveSchedule(s: Schedule) = viewModelScope.launch(Dispatchers.IO) { db.control().upsertSchedule(s); ensureService() }
    fun deleteSchedule(s: Schedule) = viewModelScope.launch(Dispatchers.IO) { db.control().deleteSchedule(s) }
    fun toggleSchedule(id: Long, on: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        schedules.value.firstOrNull { it.id == id }?.let { db.control().upsertSchedule(it.copy(enabled = on)) }
    }

    fun setFocusMinutes(m: Int) = prefs.update { it.copy(lastFocusMinutes = m) }

    fun startFocus() {
        val s = settings.value
        val p = limits.value.preset
        val now = System.currentTimeMillis()
        val inst = installed.value
        val paused = p?.let { if (it.mode == "SELECTED") csv(it.pausedPkgs) else emptySet() } ?: defaultFocusApps(inst).toSet()
        prefs.setFocus(FocusState(true, now, now + s.lastFocusMinutes * 60_000L, p?.name ?: "Focus session", p?.mode ?: "SELECTED", paused, p?.let { csv(it.allowedPkgs) } ?: emptySet(), p?.style != "HARD"))
        EnforcerService.start(ctx)
    }

    fun extendFocus() { val f = focus.value; if (f.active) prefs.setFocus(f.copy(endsAt = f.endsAt + 5 * 60_000L)) }
    fun endFocus() { val f = focus.value; if (f.canEnd) prefs.setFocus(f.copy(active = false)) }

    fun focusApps(): List<FocusAppUi> {
        val f = focus.value
        val inst = installed.value
        val pk = if (f.mode == "ALL_BUT") inst.filter { it.pkg !in f.allowedPkgs && it.category != Category.SCHOOL }.map { it.pkg } else f.pausedPkgs.toList()
        return pk.map { FocusAppUi(it, info.label(it)) }
    }
}
