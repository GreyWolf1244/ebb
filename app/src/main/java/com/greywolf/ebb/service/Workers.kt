package com.greywolf.ebb.service

import android.content.Context
import androidx.work.*
import com.greywolf.ebb.core.ExistingSetup
import com.greywolf.ebb.core.InsightsEngine
import com.greywolf.ebb.core.LockEngine
import com.greywolf.ebb.data.*
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Nightly: roll up the last 30 days of usage into the database, prune old notification counts. */
class RollupWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val repo = UsageRepository(applicationContext)
        if (!repo.hasUsageAccess()) return Result.success()
        val s = Prefs.get(applicationContext).settings.value
        val db = EbbDb.get(applicationContext)
        val ignored = db.control().prefs().filter { it.ignored }.map { it.pkg }.toSet()
        val today = repo.dayOf(System.currentTimeMillis(), s.dayStartHour)
        repo.rollup(today - 30, today, s, ignored)
        db.usage().pruneNotifs(System.currentTimeMillis() - 60L * 86_400_000L)
        return Result.success()
    }
}

/** Evening: if the user asked for it (daily/weekly) and it's not quiet hours, post the top new insight. */
class DigestWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val s = Prefs.get(ctx).settings.value
        if (s.insightNotify == "OFF") return Result.success()
        val now = LocalDateTime.now()
        if (s.insightNotify == "WEEKLY" && now.dayOfWeek.value != 7) return Result.success()
        if (s.quietEnabled && LockEngine.inWindow(0b1111111, s.quietFrom, s.quietUntil, now.dayOfWeek.value, now.hour * 60 + now.minute)) return Result.success()
        val repo = UsageRepository(ctx)
        if (!repo.hasUsageAccess()) return Result.success()
        val db = EbbDb.get(ctx)
        val today = repo.dayOf(System.currentTimeMillis(), s.dayStartHour)
        val week = repo.toAppDays(db.usage().apps(today - 7, today - 1))
        val last = repo.toAppDays(db.usage().apps(today - 14, today - 8))
        val prefs = db.control().prefs()
        val have = ExistingSetup(
            nudgePkgs = prefs.filter { it.nudgeEnabled }.map { it.pkg }.toSet(),
            bundledPkgs = prefs.filter { it.bundled }.map { it.pkg }.toSet(),
            limitPkgs = db.control().rules().map { it.pkg }.toSet(),
            hasWindDown = db.control().schedules().isNotEmpty(),
        )
        val top = InsightsEngine.generate(week, last, s.insightConfig, have).firstOrNull()
        val sums = db.usage().summaries(today - 7, today - 1)
        val score = InsightsEngine.score(week, if (sums.isEmpty()) 0 else sums.sumOf { it.pickups } / sums.size)
        Notifs.post(ctx, 4000, Notifs.INSIGHTS, "Balance score $score", top?.title ?: "Your week at a glance is ready.", "insights")
        return Result.success()
    }
}

object Work {
    private fun delayUntil(hour: Int, minute: Int): Long {
        val now = LocalDateTime.now()
        var t = now.withHour(hour).withMinute(minute).withSecond(0)
        if (!t.isAfter(now)) t = t.plusDays(1)
        return Duration.between(now, t).toMillis()
    }

    fun schedule(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        wm.enqueueUniquePeriodicWork("rollup", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RollupWorker>(24, TimeUnit.HOURS).setInitialDelay(delayUntil(3, 30), TimeUnit.MILLISECONDS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build())
        wm.enqueueUniquePeriodicWork("digest", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<DigestWorker>(24, TimeUnit.HOURS).setInitialDelay(delayUntil(18, 30), TimeUnit.MILLISECONDS).build())
        ZoneId.systemDefault()
    }
}
