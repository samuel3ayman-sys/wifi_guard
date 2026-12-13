package com.samuel.wifidataguard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationCompat
import java.util.Locale

fun formatMB(mb: Double): String =
    if (mb >= 1024) String.format(Locale.US, "%.2f GB", mb / 1024.0)
    else String.format(Locale.US, "%.0f MB", mb)

fun formatBytes(bytes: Long): String = formatMB(bytes / 1048576.0)

fun openWifiSettings(ctx: Context) {
    val flags = Intent.FLAG_ACTIVITY_NEW_TASK
    try {
        val action = if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
        ctx.startActivity(Intent(action).addFlags(flags))
    } catch (e: Exception) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(flags))
        } catch (_: Exception) {
        }
    }
}

object Alerts {
    const val CH_MONITOR = "monitor"
    const val CH_ALERT = "limit_alerts"
    const val ID_ONGOING = 1
    const val ID_WARN = 2
    const val ID_MAX = 3
    const val LEVEL_WARN = 1
    const val LEVEL_MAX = 2
    const val EXTRA_LEVEL = "level"
    const val EXTRA_BYTES = "bytes"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_MONITOR, "Background monitoring", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows today's Wi-Fi usage while monitoring is on"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "Limit alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Warning and maximum limit alerts"
                setSound(null, null) // the app plays the sound you picked itself
                enableVibration(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
        )
    }

    fun ongoing(ctx: Context): android.app.Notification {
        val s = Store.settings.value
        val u = Store.usage.value
        val usedMB = u.bytes / 1048576.0
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val blocked = BlockState.active.value
        val b = NotificationCompat.Builder(ctx, CH_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_wifi)
            .setContentTitle(if (blocked) "Internet blocked (VPN)" else "Wi-Fi today: ${formatMB(usedMB)}")
            .setContentText(
                if (blocked) "Used ${formatMB(usedMB)} today. Tap Unblock to restore internet."
                else "Warning at ${formatMB(s.warnMB.toDouble())} \u2022 Limit ${formatMB(s.maxMB.toDouble())}"
            )
            .setProgress(s.maxMB, usedMB.toInt().coerceIn(0, s.maxMB), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
        if (blocked) {
            val stop = PendingIntent.getService(
                ctx, 5,
                Intent(ctx, BlockVpnService::class.java).setAction(BlockVpnService.ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            b.addAction(0, "Unblock internet", stop)
        }
        return b.build()
    }

    fun alertIntent(ctx: Context, level: Int, bytes: Long): Intent =
        Intent(ctx, AlertActivity::class.java).apply {
            putExtra(EXTRA_LEVEL, level)
            putExtra(EXTRA_BYTES, bytes)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

    fun fire(ctx: Context, level: Int, bytes: Long, s: AppSettings) {
        val isMax = level == LEVEL_MAX
        val title = if (isMax) "Wi-Fi limit reached" else "Wi-Fi usage warning"
        val text = if (isMax)
            "You used ${formatBytes(bytes)} today. Maximum limit of ${formatMB(s.maxMB.toDouble())} reached."
        else
            "You used ${formatBytes(bytes)} today. Warning limit of ${formatMB(s.warnMB.toDouble())} passed."

        val overlayOk = s.popupEnabled && OverlayAlert.canShow(ctx)
        val intent = alertIntent(ctx, level, bytes)
        val pi = PendingIntent.getActivity(
            ctx, level, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val b = NotificationCompat.Builder(ctx, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat_wifi)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pi)
        // only needed when the on-top pop-up can't be used
        if (s.popupEnabled && !overlayOk) b.setFullScreenIntent(pi, true)

        try {
            ctx.getSystemService(NotificationManager::class.java)
                .notify(if (isMax) ID_MAX else ID_WARN, b.build())
        } catch (_: Exception) {
        }

        if (s.soundEnabled) SoundPlayer.play(ctx, level, s)

        if (s.popupEnabled) {
            val shown = OverlayAlert.show(ctx, level, bytes, s, willStop = isMax && s.stopMethod != METHOD_NONE)
            if (!shown) {
                try {
                    ctx.startActivity(intent)
                } catch (_: Exception) {
                }
            }
        }

        if (isMax) Enforcer.schedule(ctx, s)
    }

    /** Shows the pop-up (and plays the sound) without stopping anything. Used by the Preview buttons. */
    fun preview(ctx: Context, level: Int, afterSeconds: Int) {
        val app = ctx.applicationContext
        Handler(Looper.getMainLooper()).postDelayed({
            val s = Store.settings.value
            val bytes = (if (level == LEVEL_MAX) s.maxMB else s.warnMB) * 1048576L
            if (s.soundEnabled) SoundPlayer.play(app, level, s)
            if (!OverlayAlert.show(app, level, bytes, s, willStop = false, preview = true)) {
                try {
                    app.startActivity(alertIntent(app, level, bytes))
                } catch (_: Exception) {
                }
            }
        }, afterSeconds * 1000L)
    }
}
