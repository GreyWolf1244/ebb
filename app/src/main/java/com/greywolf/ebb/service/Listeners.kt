package com.greywolf.ebb.service

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent
import com.greywolf.ebb.data.AppInfo
import com.greywolf.ebb.data.EbbDb
import com.greywolf.ebb.data.NotifLog
import com.greywolf.ebb.data.Prefs
import kotlinx.coroutines.*
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

/** Counts notifications per app (never their content) and holds back "bundled" apps until the top of the hour. */
class EbbNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var bundled: Set<String> = emptySet()
    private val released = ConcurrentHashMap<String, Long>()

    override fun onListenerConnected() {
        scope.launch { EbbDb.get(this@EbbNotificationListener).control().prefsFlow().collect { l -> bundled = l.filter { it.bundled }.map { it.pkg }.toSet() } }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if (sbn.packageName == packageName || sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val now = System.currentTimeMillis()
        val rel = released[sbn.key]
        val isRelease = rel != null && now >= rel - 2_000
        if (!isRelease && Prefs.get(this).settings.value.countNotifications) {
            scope.launch { runCatching { EbbDb.get(this@EbbNotificationListener).usage().logNotif(NotifLog(pkg = sbn.packageName, ts = sbn.postTime)) } }
        }
        if (isRelease) { released.remove(sbn.key); return }
        if (sbn.packageName in bundled && n.category != Notification.CATEGORY_CALL && n.category != Notification.CATEGORY_ALARM) {
            val next = ZonedDateTime.now(ZoneId.systemDefault()).truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
            val wait = (next - now).coerceAtLeast(60_000)
            released[sbn.key] = now + wait
            runCatching { snoozeNotification(sbn.key, wait) }
        }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}

/** Optional: reports app switches instantly so locks appear faster. Never reads screen content. */
class EbbAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() { LockBus.a11yConnected = true; instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val pm = packageManager
        val info = AppInfo.get(this)
        if (pkg == "com.android.systemui") return
        if (pm.getLaunchIntentForPackage(pkg) == null && pkg !in info.launchers && pkg != packageName) return
        if (LockBus.a11yPkg != pkg) {
            LockBus.a11yPkg = pkg; LockBus.a11yAt = System.currentTimeMillis()
            LockBus.kick.value = System.nanoTime()
        }
    }
    override fun onInterrupt() {}
    override fun onUnbind(intent: Intent?): Boolean { LockBus.a11yConnected = false; instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { LockBus.a11yConnected = false; instance = null; super.onDestroy() }

    companion object { @Volatile var instance: EbbAccessibilityService? = null }
}

/**
 * Restarts the lock service after a reboot and after an in-place update (MY_PACKAGE_REPLACED: a Supply Drop install,
 * or a manual one). Supply Drop's own MY_PACKAGE_REPLACED receiver runs alongside this one.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED || intent.action == "android.intent.action.QUICKBOOT_POWERON") {
            if (Prefs.get(context).settings.value.onboarded) EnforcerService.start(context)
        }
    }
}
