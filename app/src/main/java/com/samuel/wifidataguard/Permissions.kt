package com.samuel.wifidataguard

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

data class PermStatus(
    val title: String,
    val desc: String,
    val granted: Boolean,
    val fix: (Context) -> Unit,
)

object Permissions {
    fun isXiaomi(): Boolean {
        val m = Build.MANUFACTURER.lowercase()
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco")
    }

    /** Opens the Xiaomi/MIUI/HyperOS page where "Display pop-up windows while running in the background" lives. */
    fun openXiaomiPermissions(c: Context) {
        try {
            val i = Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                .putExtra("extra_pkgname", c.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            c.startActivity(i)
        } catch (_: Exception) {
            launch(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))
        }
    }

    fun openAppDetails(c: Context) {
        launch(c, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}")))
    }

    fun launch(c: Context, i: Intent) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            try {
                c.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
    }

    fun all(ctx: Context): List<PermStatus> {
        val list = mutableListOf<PermStatus>()

        list += PermStatus(
            "Notifications",
            "Needed to show warning and limit alerts.",
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        ) { c ->
            launch(
                c, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)
            )
        }

        list += PermStatus(
            "Display over other apps",
            "Lets the alert pop up on top of Facebook, YouTube and other apps.",
            Settings.canDrawOverlays(ctx)
        ) { c ->
            launch(c, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}")))
        }

        val pm = ctx.getSystemService(PowerManager::class.java)
        list += PermStatus(
            "Unrestricted battery",
            "Stops Android from killing the monitor in the background.",
            pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: true
        ) { c ->
            launch(c, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${c.packageName}")))
        }

        if (Build.VERSION.SDK_INT >= 34) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            list += PermStatus(
                "Full-screen alerts",
                "Lets the alert open on the lock screen.",
                nm.canUseFullScreenIntent()
            ) { c ->
                launch(c, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${c.packageName}")))
            }
        }
        return list
    }
}
