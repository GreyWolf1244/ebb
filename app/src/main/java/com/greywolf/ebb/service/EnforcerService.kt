package com.greywolf.ebb.service

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.greywolf.ebb.core.*
import com.greywolf.ebb.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Watches the foreground app (~1 s polling of UsageEvents, or instant via the opt-in accessibility service),
 * runs every lock rule through [LockEngine], and shows the full-screen lock when one applies.
 */
class EnforcerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var usm: UsageStatsManager
    private lateinit var repo: UsageRepository
    private lateinit var info: AppInfo
    private lateinit var prefs: Prefs
    private lateinit var db: EbbDb
    private lateinit var pm: PowerManager

    @Volatile private var rules: List<LockRule> = emptyList()
    @Volatile private var schedules: List<Schedule> = emptyList()
    @Volatile private var appPrefs: Map<String, AppPrefs> = emptyMap()

    private val usage = HashMap<String, Long>()
    private var baselineDay = -1
    private var baselineAt = 0L
    private var trackCur: String? = null
    private var trackT = 0L
    private var lastTick = 0L
    private var lastShown = 0L
    private var lastShownPkg: String? = null
    private val sessionStart = HashMap<String, Long>()
    private val lastSeen = HashMap<String, Long>()
    private val nudged = HashSet<String>()
    private var lastStatus = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        repo = UsageRepository(this); info = AppInfo.get(this); prefs = Prefs.get(this); db = EbbDb.get(this)
        pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        Notifs.channels(this)
        RuleStates.init(this)
        startFg("Keeping an eye on your limits")
        scope.launch { db.control().rulesFlow().collect { rules = it } }
        scope.launch { db.control().schedulesFlow().collect { schedules = it } }
        scope.launch { db.control().prefsFlow().collect { l -> appPrefs = l.associateBy { it.pkg }; info.overrides = l.mapNotNull { p -> p.category?.let { c -> Category.entries.firstOrNull { it.name == c }?.let { p.pkg to it } } }.toMap() } }
        scope.launch { loop() }
    }

    private fun startFg(text: String) {
        lastStatus = text
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, Notifs.status(this, text), type)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        RuleStates.flush(true)
        scope.cancel()
        super.onDestroy()
    }

    private fun pollForeground(now: Long): String? {
        if (!pm.isInteractive) { trackCur = null; trackT = now; return null }
        if (LockBus.a11yConnected && LockBus.a11yPkg != null && now - trackT < 120_000) {
            // Accessibility reports switches instantly; still advance the event cursor so we stay in sync.
        }
        val from = if (trackT == 0L) now - 3_600_000L else trackT - 1_000
        val ev = runCatching { usm.queryEvents(from, now) }.getOrNull()
        if (ev != null) {
            val e = UsageEvents.Event()
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e)
                when (e.eventType) {
                    UsageEvents.Event.ACTIVITY_RESUMED -> trackCur = e.packageName
                    UsageEvents.Event.ACTIVITY_PAUSED -> if (trackCur == e.packageName) trackCur = null
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN -> trackCur = null
                }
            }
        }
        trackT = now
        if (LockBus.a11yConnected) {
            val a = LockBus.a11yPkg
            if (a != null && LockBus.a11yAt > now - 30 * 60_000L && (trackCur == null || LockBus.a11yAt >= now - 1500)) return a
        }
        return trackCur
    }

    private fun nextOccurrence(minuteOfDay: Int, now: Long): Long {
        val z = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(z).toLocalDate()
        var t = today.atStartOfDay(z).plusMinutes(minuteOfDay.toLong()).toInstant().toEpochMilli()
        if (t <= now) t = today.plusDays(1).atStartOfDay(z).plusMinutes(minuteOfDay.toLong()).toInstant().toEpochMilli()
        return t
    }

    private suspend fun loop() {
        var lastFlush = 0L
        var lastPending = 0L
        while (currentCoroutineContext().isActive) {
            val now = System.currentTimeMillis()
            runCatching { tick(now) }
            if (now - lastFlush > 10_000) { RuleStates.flush(); lastFlush = now }
            if (now - lastPending > 60_000) { runCatching { applyPending(now) }; lastPending = now }
            val wait = if (pm.isInteractive) 1000L else 5000L
            withTimeoutOrNull(wait) { LockBus.kick.drop(1).first() }
        }
    }

    private suspend fun tick(now: Long) {
        val s = prefs.settings.value
        val focus = prefs.focus.value
        val z = ZoneId.systemDefault()
        val zt = Instant.ofEpochMilli(now).atZone(z)
        val day = repo.dayOf(now, s.dayStartHour)
        val ignored = appPrefs.values.filter { it.ignored }.map { it.pkg }.toSet()
        if (day != baselineDay || now - baselineAt > 10 * 60_000L) {
            val d = repo.computeDay(day, s, ignored)
            synchronized(usage) { usage.clear(); d.apps.values.forEach { usage[it.pkg] = it.fgMs } }
            baselineDay = day; baselineAt = now
        }
        val fg = pollForeground(now)
        val delta = if (lastTick == 0L) 0L else (now - lastTick).coerceIn(0, 5_000)
        lastTick = now
        if (fg != null && !info.isInfra(fg) && fg !in ignored) synchronized(usage) { usage[fg] = (usage[fg] ?: 0) + delta }

        // Nudges: continuous session per app
        if (fg != null && !info.isInfra(fg)) {
            if (now - (lastSeen[fg] ?: 0) > 60_000) sessionStart[fg] = now
            lastSeen[fg] = now
            val p = appPrefs[fg]
            val st = sessionStart[fg] ?: now
            if (s.nudgesOn && p != null && p.nudgeEnabled && now - st >= p.nudgeMin * 60_000L) {
                val key = "$fg@$st"
                if (nudged.add(key)) Notifs.post(this, 3000 + (fg.hashCode() and 0xFFF), Notifs.NUDGES,
                    "${p.nudgeMin} minutes on ${info.label(fg)}", "A good moment to look up, stretch, or switch to something else.")
            }
        }

        // Focus timer finished?
        if (focus.active && now >= focus.endsAt) {
            prefs.setFocus(focus.copy(active = false))
            Notifs.post(this, 2001, Notifs.NUDGES, "Focus done", "${Fmt.minutes(((focus.endsAt - focus.startedAt) / 60_000).toInt())} of focus. Nice work.")
        }
        val statusText = if (prefs.focus.value.active) "Focus on · ends ${Fmt.clock(Instant.ofEpochMilli(prefs.focus.value.endsAt).atZone(z).let { it.hour * 60 + it.minute })}" else "Keeping an eye on your limits"
        if (statusText != lastStatus) startFg(statusText)

        val covering = LockBus.coveringPkg
        val target = if (covering != null && (fg == null || fg == packageName)) covering else fg
        if (target == null || info.isInfra(target)) return
        val isFg = fg == target
        val used = synchronized(usage) { usage[target] ?: 0L }
        val ctxBase = TickCtx(now, day, zt.hour * 60 + zt.minute, zt.dayOfWeek.value, isFg, if (isFg) delta else 0, used)
        val decisions = ArrayList<Decision>()
        var scheduleName: String? = null
        if (s.enforcementOn && target !in ignored) {
            for (r in rules) {
                if (r.pkg != target || r.origin.startsWith("pending")) continue
                val ctx = ctxBase.copy(
                    ruleAgeDays = ((now - r.createdAt) / 86_400_000L).toInt().coerceAtLeast(0),
                    nextResetAt = nextOccurrence(r.resetMinute, now),
                    windowEndsAt = nextOccurrence(r.untilMin, now),
                )
                val (ns, d) = LockEngine.tick(r, RuleStates.get(r.id), ctx)
                RuleStates.put(r.id, ns)
                decisions += d
            }
            val cat = info.category(target)
            if (cat != Category.SCHOOL) for (sc in schedules) {
                if (!sc.enabled) continue
                val cats = sc.categories.split(",").filter { it.isNotBlank() }
                val pkgs = sc.pkgs.split(",").filter { it.isNotBlank() }
                if (cat.name !in cats && target !in pkgs) continue
                if (!LockEngine.inWindow(sc.days, sc.fromMin, sc.untilMin, ctxBase.dayOfWeek, ctxBase.minuteOfDay)) continue
                if ((LockBus.scheduleBypass[sc.id] ?: 0) > now) continue
                decisions += Decision.Locked(-sc.id, nextOccurrence(sc.untilMin, now), Emergency.WAIT, 30, false, 0, "schedule")
                scheduleName = sc.name
            }
        }
        val f = prefs.focus.value
        if (f.active && now < f.endsAt) {
            val paused = if (f.mode == "ALL_BUT") target !in f.allowedPkgs && info.category(target) != Category.SCHOOL else target in f.pausedPkgs
            if (paused) decisions += Decision.Focus(f.endsAt, f.label, f.canEnd)
        }
        val best = LockEngine.strictest(decisions)
        val label = info.label(target)
        if (best != Decision.Allow) {
            LockBus.current.value = LockRequest(target, label, best, used, scheduleName.takeIf { best is Decision.Locked && best.ruleId < 0 })
            if (isFg && (lastShownPkg != target || now - lastShown > 1500)) {
                lastShown = now; lastShownPkg = target
                showLock(target, label, best)
            }
        } else if (covering == target) {
            LockBus.current.value = LockRequest(target, label, Decision.Allow, used)
        }
    }

    private fun showLock(pkg: String, label: String, d: Decision) {
        val i = Intent(this, com.greywolf.ebb.LockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            .putExtra("pkg", pkg)
        val canStart = Build.VERSION.SDK_INT < 29 || AndroidSettings.canDrawOverlays(this) || LockBus.a11yConnected
        runCatching { startActivity(i) }
        if (!canStart) {
            val what = when (d) { is Decision.Break -> "Time for a breather"; is Decision.Paused -> "$label is paused"; is Decision.Locked -> "$label is locked"; is Decision.Focus -> "Paused for focus"; else -> "" }
            Notifs.post(this, 2500, Notifs.LOCKS, what, "Turn on “Display over other apps” for Ebb so the lock screen can appear.", "settings")
        }
    }

    private suspend fun applyPending(now: Long) {
        val all = db.control().rules()
        for (p in all.filter { it.origin.startsWith("pending") && it.lockedUntil <= now }) {
            val origId = p.origin.substringAfter(":").toLongOrNull()
            val orig = origId?.let { id -> all.firstOrNull { it.id == id } }
            if (p.origin.startsWith("pending-delete")) { orig?.let { db.control().deleteRule(it); RuleStates.remove(it.id) } }
            else if (orig != null) db.control().upsertRule(p.copy(id = orig.id, origin = orig.origin, enabled = true, lockedUntil = 0, createdAt = orig.createdAt))
            db.control().deleteRule(p)
        }
    }

    companion object {
        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, EnforcerService::class.java)) }
        }
    }
}
