package com.samuel.wifidataguard

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val warnMB: Int = 500,
    val maxMB: Int = 1000,
    val monitoring: Boolean = true,
    val soundEnabled: Boolean = true,
    /** null = default notification sound, "" = silent, otherwise a sound URI */
    val soundUri: String? = null,
    val popupEnabled: Boolean = true,
    val autoOpenWifi: Boolean = true,
)

data class UsageState(
    val day: String = "",
    val bytes: Long = 0L,
    /** previous days (date, bytes), oldest first */
    val history: List<Pair<String, Long>> = emptyList(),
)

/**
 * Single source of truth for settings and usage. The UI, the background service
 * and the alert screen all read from here, so numbers can never go out of sync.
 */
object Store {
    private lateinit var prefs: SharedPreferences
    private val _settings = MutableStateFlow(AppSettings())
    private val _usage = MutableStateFlow(UsageState())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()
    val usage: StateFlow<UsageState> = _usage.asStateFlow()
    private var ready = false

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        prefs = context.applicationContext.getSharedPreferences("wifi_guard", Context.MODE_PRIVATE)
        _settings.value = AppSettings(
            warnMB = prefs.getInt("warnMB", 500),
            maxMB = prefs.getInt("maxMB", 1000),
            monitoring = prefs.getBoolean("monitoring", true),
            soundEnabled = prefs.getBoolean("soundEnabled", true),
            soundUri = prefs.getString("soundUri", null),
            popupEnabled = prefs.getBoolean("popupEnabled", true),
            autoOpenWifi = prefs.getBoolean("autoOpenWifi", true),
        )
        val history = (prefs.getString("history", "") ?: "")
            .split(';')
            .mapNotNull { item ->
                val i = item.lastIndexOf(':')
                if (i <= 0) null else item.substring(i + 1).toLongOrNull()?.let { item.substring(0, i) to it }
            }
        _usage.value = UsageState(
            day = prefs.getString("day", "") ?: "",
            bytes = prefs.getLong("bytes", 0L),
            history = history,
        )
        ready = true
    }

    @Synchronized
    fun updateSettings(block: (AppSettings) -> AppSettings) {
        val old = _settings.value
        val new = block(old)
        prefs.edit()
            .putInt("warnMB", new.warnMB)
            .putInt("maxMB", new.maxMB)
            .putBoolean("monitoring", new.monitoring)
            .putBoolean("soundEnabled", new.soundEnabled)
            .putString("soundUri", new.soundUri)
            .putBoolean("popupEnabled", new.popupEnabled)
            .putBoolean("autoOpenWifi", new.autoOpenWifi)
            .apply()
        // When monitoring is switched off, forget the baseline so that traffic
        // used while paused is not added to today's counter later.
        if (old.monitoring && !new.monitoring) lastTotal = -1L
        _settings.value = new
    }

    @Synchronized
    fun setUsage(u: UsageState) {
        prefs.edit()
            .putString("day", u.day)
            .putLong("bytes", u.bytes)
            .putString("history", u.history.joinToString(";") { "${it.first}:${it.second}" })
            .apply()
        _usage.value = u
    }

    @Synchronized
    fun resetToday() {
        setUsage(_usage.value.copy(bytes = 0L))
        warnAlerted = false
        lastMaxAlertAt = 0L
    }

    // ---- engine internals (not shown in the UI) ----
    var lastTotal: Long
        get() = prefs.getLong("lastTotal", -1L)
        set(v) { prefs.edit().putLong("lastTotal", v).apply() }

    var bootTime: Long
        get() = prefs.getLong("bootTime", 0L)
        set(v) { prefs.edit().putLong("bootTime", v).apply() }

    var warnAlerted: Boolean
        get() = prefs.getBoolean("warnAlerted", false)
        set(v) { prefs.edit().putBoolean("warnAlerted", v).apply() }

    var lastMaxAlertAt: Long
        get() = prefs.getLong("lastMaxAlertAt", 0L)
        set(v) { prefs.edit().putLong("lastMaxAlertAt", v).apply() }
}
