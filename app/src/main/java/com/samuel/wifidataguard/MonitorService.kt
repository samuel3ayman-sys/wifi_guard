package com.samuel.wifidataguard

import android.app.Application
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WifiGuardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Alerts.createChannels(this)
    }
}

class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        Alerts.createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = Alerts.ongoing(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Alerts.ID_ONGOING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Alerts.ID_ONGOING, n)
        }
        if (job?.isActive != true) {
            job = scope.launch {
                // re-check immediately whenever the user changes any setting
                launch { Store.settings.drop(1).collect { runTick() } }
                while (isActive) {
                    runTick()
                    delay(INTERVAL_MS)
                }
            }
        }
        return START_STICKY
    }

    private fun runTick() {
        try {
            if (!Store.settings.value.monitoring) {
                stopSelf()
                return
            }
            UsageEngine.tick(this)
            getSystemService(NotificationManager::class.java)
                .notify(Alerts.ID_ONGOING, Alerts.ongoing(this))
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val INTERVAL_MS = 15_000L

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, MonitorService::class.java))
            } catch (_: Exception) {
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, MonitorService::class.java))
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        Store.init(context)
        val s = Store.settings.value
        if (s.monitoring && s.startOnBoot) MonitorService.start(context)
    }
}

/** Turns monitoring on/off everywhere (service, VPN block, setting). */
fun setMonitoring(ctx: Context, on: Boolean) {
    Store.updateSettings { it.copy(monitoring = on) }
    if (on) {
        MonitorService.start(ctx)
    } else {
        MonitorService.stop(ctx)
        BlockVpnService.stop(ctx)
    }
}
