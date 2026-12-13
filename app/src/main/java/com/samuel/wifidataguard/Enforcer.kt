package com.samuel.wifidataguard

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Stops the Wi-Fi when the maximum limit is reached, using the method chosen in the Action tab
 * and (optionally) falling back to the other methods if it does not work.
 */
object Enforcer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var job: Job? = null
    @Volatile private var cancelled = false

    fun methodName(m: Int): String = when (m) {
        METHOD_DIRECT -> "Wi-Fi control"
        METHOD_ACCESS -> "Accessibility"
        METHOD_VPN -> "VPN block"
        METHOD_OPEN -> "Open Wi-Fi settings"
        else -> "Alert only"
    }

    fun order(s: AppSettings): List<Int> {
        if (s.stopMethod == METHOD_NONE) return emptyList()
        val all = listOf(METHOD_DIRECT, METHOD_ACCESS, METHOD_VPN, METHOD_OPEN)
        return if (s.fallback) listOf(s.stopMethod) + all.filter { it != s.stopMethod } else listOf(s.stopMethod)
    }

    fun cancel() {
        cancelled = true
        WifiAccessibilityService.cancelRequest()
    }

    fun schedule(ctx: Context, s: AppSettings) {
        if (s.stopMethod == METHOD_NONE) return
        if (job?.isActive == true) return
        val app = ctx.applicationContext
        cancelled = false
        job = scope.launch {
            try {
                val wm = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
                if (!wm.isWifiEnabled) {
                    OverlayAlert.setStatus("Wi-Fi is already off.")
                    return@launch
                }
                var left = s.graceSeconds
                while (left > 0 && !cancelled) {
                    OverlayAlert.setStatus("Stopping Wi-Fi in $left s...", pending = true)
                    delay(1000)
                    left--
                }
                if (cancelled) {
                    OverlayAlert.setStatus("Cancelled. Wi-Fi stays on.")
                    return@launch
                }
                OverlayAlert.setStatus("Stopping Wi-Fi...")
                val result = runMethods(app, s, wm)
                OverlayAlert.setStatus(result, showUnblock = BlockState.active.value)
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun runMethods(app: Context, s: AppSettings, wm: WifiManager): String {
        for (m in order(s)) {
            when (m) {
                METHOD_DIRECT -> if (tryDirect(wm)) return "Wi-Fi turned off."
                METHOD_ACCESS -> if (tryAccessibility(app, wm)) return "Wi-Fi turned off."
                METHOD_VPN -> if (tryVpn(app)) return "Internet blocked with VPN."
                METHOD_OPEN -> {
                    openWifiSettings(app)
                    return "Could not switch Wi-Fi off by itself. Turn it off in the Wi-Fi panel."
                }
            }
        }
        return "Could not stop Wi-Fi automatically."
    }

    private suspend fun waitWifiOff(wm: WifiManager, ms: Long): Boolean {
        val end = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < end) {
            val st = wm.wifiState
            if (st == WifiManager.WIFI_STATE_DISABLED || st == WifiManager.WIFI_STATE_DISABLING) return true
            delay(250)
        }
        return false
    }

    private suspend fun tryDirect(wm: WifiManager): Boolean {
        @Suppress("DEPRECATION")
        val accepted = try {
            wm.setWifiEnabled(false)
        } catch (e: Exception) {
            false
        }
        if (!accepted) return false
        return waitWifiOff(wm, 4000)
    }

    private suspend fun tryAccessibility(app: Context, wm: WifiManager): Boolean {
        if (!WifiAccessibilityService.isEnabled(app)) return false
        WifiAccessibilityService.requestDisable()
        openWifiSettings(app)
        val ok = waitWifiOff(wm, 12_000)
        if (!ok) WifiAccessibilityService.cancelRequest()
        return ok
    }

    private suspend fun tryVpn(app: Context): Boolean {
        if (!BlockVpnService.start(app)) return false
        val end = SystemClock.elapsedRealtime() + 3000
        while (SystemClock.elapsedRealtime() < end) {
            if (BlockState.active.value) return true
            delay(200)
        }
        return BlockState.active.value
    }

    // ---------------- tests used by the Action tab ----------------

    private fun toast(app: Context, msg: String) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(app, msg, Toast.LENGTH_LONG).show() }
    }

    /** Switches Wi-Fi off for 3 seconds and back on, to check that "Wi-Fi control" works on this phone. */
    fun testDirect(ctx: Context) {
        val app = ctx.applicationContext
        scope.launch {
            val wm = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
            if (!wm.isWifiEnabled) {
                toast(app, "Turn Wi-Fi on first, then test.")
                return@launch
            }
            toast(app, "Testing: Wi-Fi will go off for 3 seconds...")
            val ok = tryDirect(wm)
            if (ok) {
                delay(3000)
                @Suppress("DEPRECATION")
                try { wm.setWifiEnabled(true) } catch (_: Exception) {}
                toast(app, "Wi-Fi control works on this phone.")
            } else {
                toast(app, "Blocked by the system. Allow 'Wi-Fi control' in the app's permissions, or use another method.")
            }
        }
    }

    /** Blocks the internet with the VPN for 5 seconds. */
    fun testVpn(ctx: Context) {
        val app = ctx.applicationContext
        scope.launch {
            if (!BlockVpnService.start(app)) {
                toast(app, "VPN permission is not allowed yet.")
                return@launch
            }
            toast(app, "Internet is blocked for 5 seconds...")
            delay(5000)
            BlockVpnService.stop(app)
        }
    }
}
