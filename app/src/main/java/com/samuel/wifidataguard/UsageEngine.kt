package com.samuel.wifidataguard

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.SystemClock
import java.time.LocalDate
import kotlin.math.abs

/**
 * Measures Wi-Fi traffic (all device traffic minus mobile-data traffic),
 * keeps a per-day counter and decides when to alert.
 * Limits are read from [Store] on every tick, so changes apply immediately.
 */
object UsageEngine {
    private fun wifiTotalBytes(): Long {
        val mobileRx = TrafficStats.getMobileRxBytes()
        val mobileTx = TrafficStats.getMobileTxBytes()
        val totalRx = TrafficStats.getTotalRxBytes()
        val totalTx = TrafficStats.getTotalTxBytes()
        if (totalRx < 0 || totalTx < 0) return -1L
        val mobile = (if (mobileRx < 0) 0L else mobileRx) + (if (mobileTx < 0) 0L else mobileTx)
        return (totalRx + totalTx - mobile).coerceAtLeast(0L)
    }

    private fun isWifiConnected(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    @Synchronized
    fun tick(context: Context) {
        val ctx = context.applicationContext
        Store.init(ctx)
        val s = Store.settings.value
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toString()
        var u = Store.usage.value

        // ---- day rollover ----
        if (u.day != today) {
            val hist = if (u.day.isNotEmpty()) (u.history + (u.day to u.bytes)).takeLast(6) else u.history
            u = UsageState(today, 0L, hist)
            Store.warnAlerted = false
            Store.lastMaxAlertAt = 0L
            BlockVpnService.stop(ctx) // a new day starts with the internet unblocked
        }

        // ---- count new Wi-Fi traffic since the last tick ----
        val cur = wifiTotalBytes()
        val bootTime = now - SystemClock.elapsedRealtime()
        if (cur >= 0) {
            val last = Store.lastTotal
            val rebooted = last >= 0 && abs(bootTime - Store.bootTime) > 120_000L
            var delta = 0L
            when {
                last < 0 -> Store.lastTotal = cur
                rebooted -> { delta = cur; Store.lastTotal = cur }
                cur >= last -> { delta = cur - last; Store.lastTotal = cur }
                // cur < last without reboot = tiny read glitch, ignore it
            }
            if (delta > 0) u = u.copy(bytes = u.bytes + delta)
        }
        Store.bootTime = bootTime
        Store.setUsage(u)

        if (!s.monitoring) return

        // ---- decide on alerts ----
        val usedMB = u.bytes / 1048576.0
        if (usedMB < s.warnMB) Store.warnAlerted = false
        if (usedMB < s.maxMB) {
            Store.lastMaxAlertAt = 0L
            // limit was raised or the counter was reset: release the VPN block
            BlockVpnService.stop(ctx)
        }

        if (usedMB >= s.maxMB && s.maxEnabled) {
            val first = Store.lastMaxAlertAt == 0L
            val repeat = s.repeatMinutes > 0 &&
                !BlockState.active.value &&
                isWifiConnected(ctx) &&
                now - Store.lastMaxAlertAt >= s.repeatMinutes * 60_000L
            if (first || repeat) {
                Store.lastMaxAlertAt = now
                Alerts.fire(ctx, Alerts.LEVEL_MAX, u.bytes, s)
            }
        } else if (usedMB >= s.warnMB && usedMB < s.maxMB && s.warnEnabled && !Store.warnAlerted) {
            Store.warnAlerted = true
            Alerts.fire(ctx, Alerts.LEVEL_WARN, u.bytes, s)
        }
    }
}
