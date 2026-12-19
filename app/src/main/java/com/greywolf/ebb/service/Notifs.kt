package com.greywolf.ebb.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.greywolf.ebb.MainActivity
import com.greywolf.ebb.R

object Notifs {
    const val STATUS = "status"
    const val NUDGES = "nudges"
    const val INSIGHTS = "insights"
    const val LOCKS = "locks"

    fun channels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(STATUS, "Ebb running", NotificationManager.IMPORTANCE_MIN).apply { description = "Keeps locks and timers working"; setShowBadge(false) },
            NotificationChannel(NUDGES, "Session nudges", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Gentle reminders after a long session" },
            NotificationChannel(INSIGHTS, "Insights", NotificationManager.IMPORTANCE_LOW).apply { description = "New suggestions about your week" },
            NotificationChannel(LOCKS, "Locks", NotificationManager.IMPORTANCE_HIGH).apply { description = "When an app is paused or locked" },
        ))
    }

    fun openApp(ctx: Context, route: String? = null): PendingIntent =
        PendingIntent.getActivity(ctx, route.hashCode(), Intent(ctx, MainActivity::class.java).putExtra("route", route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun status(ctx: Context, text: String) = NotificationCompat.Builder(ctx, STATUS)
        .setSmallIcon(R.drawable.ic_stat_ebb).setContentTitle("Ebb").setContentText(text)
        .setOngoing(true).setSilent(true).setPriority(NotificationCompat.PRIORITY_MIN)
        .setContentIntent(openApp(ctx)).build()

    fun post(ctx: Context, id: Int, channel: String, title: String, text: String, route: String? = null) {
        val n = NotificationCompat.Builder(ctx, channel).setSmallIcon(R.drawable.ic_stat_ebb)
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true).setContentIntent(openApp(ctx, route)).setColor(0xFF5FE3C0.toInt()).build()
        runCatching { NotificationManagerCompat.from(ctx).notify(id, n) }
    }
}
