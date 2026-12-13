package com.samuel.wifidataguard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun soundTitle(ctx: Context, spec: String?, isMax: Boolean): String = when {
    spec == null -> if (isMax) "Built-in sound (max_limit.mp3)" else "Built-in sound (limit.mp3)"
    spec.isEmpty() -> "Silent"
    else -> displayName(ctx, Uri.parse(spec)) ?: "Custom sound"
}

private fun displayName(ctx: Context, uri: Uri): String? {
    var name: String? = null
    try {
        val c = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        if (c != null) {
            try {
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0) name = c.getString(i)
                }
            } finally {
                c.close()
            }
        }
    } catch (_: Exception) {
    }
    if (name != null) return name
    return try {
        RingtoneManager.getRingtone(ctx, uri)?.getTitle(ctx)
    } catch (_: Exception) {
        null
    }
}

@Composable
fun ActionScreen() {
    val ctx = LocalContext.current
    val s by Store.settings.collectAsState()
    val tick = rememberResumeTick()
    var vpnTick by remember { mutableIntStateOf(0) }
    val overlayOk = remember(tick) { OverlayAlert.canShow(ctx) }
    val accessOk = remember(tick) { WifiAccessibilityService.isEnabled(ctx) }
    val vpnOk = remember(tick, vpnTick) { BlockVpnService.consentIntent(ctx) == null }

    var pendingLevel by remember { mutableIntStateOf(Alerts.LEVEL_WARN) }
    var soundDialog by remember { mutableIntStateOf(0) } // 0 = closed, 1 = warning, 2 = limit

    fun setSound(level: Int, spec: String?) {
        Store.updateSettings { if (level == Alerts.LEVEL_MAX) it.copy(maxSound = spec) else it.copy(warnSound = spec) }
    }

    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri: Uri? = r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            setSound(pendingLevel, uri?.toString() ?: "")
        }
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            setSound(pendingLevel, uri.toString())
        }
    }
    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        vpnTick++
    }

    Page {
        H1("Action", "What the app does when a limit is reached.")

        // ---------------- monitoring ----------------
        SectionCard {
            ToggleRow(
                title = "Monitoring",
                subtitle = if (s.monitoring) "On: counting Wi-Fi data in the background" else "Off: nothing is counted or blocked",
                checked = s.monitoring,
                onChange = { on -> setMonitoring(ctx, on) },
            )
        }

        // ---------------- alerts ----------------
        SectionCard {
            SectionTitle("Alerts")
            ToggleRow(
                title = "Warning alert",
                subtitle = "At ${formatMB(s.warnMB.toDouble())}",
                checked = s.warnEnabled,
                onChange = { v -> Store.updateSettings { it.copy(warnEnabled = v) } },
            )
            HorizontalDivider(color = Pal.Track)
            ToggleRow(
                title = "Limit alert",
                subtitle = "At ${formatMB(s.maxMB.toDouble())}",
                checked = s.maxEnabled,
                onChange = { v -> Store.updateSettings { it.copy(maxEnabled = v) } },
            )
            HorizontalDivider(color = Pal.Track)
            ToggleRow(
                title = "Pop-up window",
                subtitle = "Appears on top of any app the moment a limit is reached",
                checked = s.popupEnabled,
                onChange = { v -> Store.updateSettings { it.copy(popupEnabled = v) } },
            )
            if (s.popupEnabled && !overlayOk) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Needs \"Display over other apps\" to appear on top of other apps.",
                        color = Pal.Red, fontSize = 12.sp, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        Permissions.launch(
                            ctx,
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                        )
                    }) { Text("Fix", color = Pal.Cyan) }
                }
            }
        }

        // ---------------- sounds ----------------
        SectionCard {
            SectionTitle("Sounds")
            ToggleRow(
                title = "Play sound",
                subtitle = "Off = notification and pop-up only",
                checked = s.soundEnabled,
                onChange = { v -> Store.updateSettings { it.copy(soundEnabled = v) } },
            )
            HorizontalDivider(color = Pal.Track)
            SoundRow(
                title = "Warning sound",
                name = soundTitle(ctx, s.warnSound, false),
                enabled = s.soundEnabled,
                onPlay = { SoundPlayer.playSpec(ctx, s.warnSound, false, s.soundStream, false) },
                onChange = { soundDialog = 1 },
            )
            SoundRow(
                title = "Limit sound",
                name = soundTitle(ctx, s.maxSound, true),
                enabled = s.soundEnabled,
                onPlay = { SoundPlayer.playSpec(ctx, s.maxSound, true, s.soundStream, false) },
                onChange = { soundDialog = 2 },
            )
            HorizontalDivider(color = Pal.Track)
            Text("Play on", color = Pal.Text, fontWeight = FontWeight.Medium)
            ChoiceChips(
                options = listOf("Alarm volume" to 0, "Media volume" to 1, "Notification volume" to 2),
                selected = s.soundStream,
                onSelect = { v -> Store.updateSettings { it.copy(soundStream = v) } },
            )
            ToggleRow(
                title = "Repeat sound",
                subtitle = "Keeps playing (up to 30 s) until you dismiss the pop-up",
                checked = s.repeatSound,
                enabled = s.soundEnabled,
                onChange = { v -> Store.updateSettings { it.copy(repeatSound = v) } },
            )
        }

        // ---------------- stop method ----------------
        SectionCard {
            SectionTitle("When the limit is reached", "Choose how the app stops your Wi-Fi.")
            MethodRow(
                selected = s.stopMethod == METHOD_NONE,
                title = "Alert only",
                desc = "Do not stop anything, just warn me.",
                onSelect = { Store.updateSettings { it.copy(stopMethod = METHOD_NONE) } },
            )
            MethodRow(
                selected = s.stopMethod == METHOD_DIRECT,
                title = "Wi-Fi control (turn Wi-Fi off)",
                desc = "Switches Wi-Fi off directly, no taps needed. Needs the \"Wi-Fi control\" permission to be allowed.",
                actionLabel = "Test",
                onAction = { Enforcer.testDirect(ctx) },
                onSelect = { Store.updateSettings { it.copy(stopMethod = METHOD_DIRECT) } },
            )
            MethodRow(
                selected = s.stopMethod == METHOD_ACCESS,
                title = "Accessibility",
                desc = "Opens the Wi-Fi panel and taps the Wi-Fi switch for you.",
                status = if (accessOk) "Enabled" else "Not enabled yet",
                statusColor = if (accessOk) Pal.Green else Pal.Amber,
                actionLabel = if (accessOk) null else "Enable",
                onAction = { Permissions.launch(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                onSelect = { Store.updateSettings { it.copy(stopMethod = METHOD_ACCESS) } },
            )
            MethodRow(
                selected = s.stopMethod == METHOD_VPN,
                title = "VPN block",
                desc = "Blocks internet for every app with a local VPN (also blocks mobile data while active). Releases when Wi-Fi disconnects or a new day starts.",
                status = if (vpnOk) "Allowed" else "Needs your permission once",
                statusColor = if (vpnOk) Pal.Green else Pal.Amber,
                actionLabel = if (vpnOk) "Test" else "Allow",
                onAction = {
                    val i = BlockVpnService.consentIntent(ctx)
                    if (i != null) vpnLauncher.launch(i) else Enforcer.testVpn(ctx)
                },
                onSelect = { Store.updateSettings { it.copy(stopMethod = METHOD_VPN) } },
            )
            MethodRow(
                selected = s.stopMethod == METHOD_OPEN,
                title = "Open Wi-Fi settings",
                desc = "Opens the Wi-Fi panel and you switch it off yourself.",
                onSelect = { Store.updateSettings { it.copy(stopMethod = METHOD_OPEN) } },
            )
            HorizontalDivider(color = Pal.Track)
            ToggleRow(
                title = "Try the other methods if it fails",
                subtitle = "Order: Wi-Fi control, Accessibility, VPN block, open settings",
                checked = s.fallback,
                enabled = s.stopMethod != METHOD_NONE,
                onChange = { v -> Store.updateSettings { it.copy(fallback = v) } },
            )
            Text("Wait before stopping", color = Pal.Text, fontWeight = FontWeight.Medium)
            Text("The pop-up counts down and lets you press \"Keep Wi-Fi on\".", color = Pal.Muted, fontSize = 12.sp)
            ChoiceChips(
                options = listOf("Now" to 0, "5 s" to 5, "10 s" to 10, "30 s" to 30),
                selected = s.graceSeconds,
                onSelect = { v -> Store.updateSettings { it.copy(graceSeconds = v) } },
            )
            Text("If Wi-Fi is switched on again, stop it again after", color = Pal.Text, fontWeight = FontWeight.Medium)
            ChoiceChips(
                options = listOf("Never" to 0, "1 min" to 1, "5 min" to 5, "10 min" to 10, "30 min" to 30),
                selected = s.repeatMinutes,
                onSelect = { v -> Store.updateSettings { it.copy(repeatMinutes = v) } },
            )
        }

        // ---------------- preview ----------------
        SectionCard {
            SectionTitle("Preview", "Press a button, then switch to another app (Facebook, YouTube...). The pop-up appears after 5 seconds. Nothing is stopped.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        toast(ctx, "Switch to another app now...")
                        Alerts.preview(ctx, Alerts.LEVEL_WARN, 5)
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Warning", color = Pal.Amber, maxLines = 1) }
                OutlinedButton(
                    onClick = {
                        toast(ctx, "Switch to another app now...")
                        Alerts.preview(ctx, Alerts.LEVEL_MAX, 5)
                    },
                    modifier = Modifier.weight(1f),
                ) { Text("Limit", color = Pal.Red, maxLines = 1) }
            }
        }
    }

    if (soundDialog != 0) {
        val lvl = if (soundDialog == 2) Alerts.LEVEL_MAX else Alerts.LEVEL_WARN
        val current = if (lvl == Alerts.LEVEL_MAX) s.maxSound else s.warnSound
        AlertDialog(
            onDismissRequest = { soundDialog = 0 },
            title = { Text(if (lvl == Alerts.LEVEL_MAX) "Limit sound" else "Warning sound") },
            text = {
                Column {
                    DialogOption("Built-in sound") { setSound(lvl, null); soundDialog = 0 }
                    DialogOption("Phone sounds...") {
                        pendingLevel = lvl
                        soundDialog = 0
                        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alert sound")
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                            if (current != null && current.isNotEmpty()) {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(current))
                            }
                        }
                        ringtoneLauncher.launch(i)
                    }
                    DialogOption("Choose an audio file...") {
                        pendingLevel = lvl
                        soundDialog = 0
                        fileLauncher.launch(arrayOf("audio/*"))
                    }
                    DialogOption("Silent") { setSound(lvl, ""); soundDialog = 0 }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { soundDialog = 0 }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DialogOption(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = Pal.Text,
        fontSize = 16.sp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 14.dp, horizontal = 8.dp),
    )
}

@Composable
private fun SoundRow(title: String, name: String, enabled: Boolean, onPlay: () -> Unit, onChange: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) Pal.Text else Pal.Muted, fontWeight = FontWeight.Medium)
            Text(name, color = Pal.Muted, fontSize = 12.sp, maxLines = 1)
        }
        TextButton(onClick = onPlay, enabled = enabled) { Text("Play", color = if (enabled) Pal.Green else Pal.Muted) }
        TextButton(onClick = onChange, enabled = enabled) { Text("Change", color = if (enabled) Pal.Cyan else Pal.Muted) }
    }
}

@Composable
private fun MethodRow(
    selected: Boolean,
    title: String,
    desc: String,
    status: String? = null,
    statusColor: Color = Pal.Muted,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    onSelect: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onSelect() }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = onSelect,
            colors = RadioButtonDefaults.colors(selectedColor = Pal.Cyan, unselectedColor = Pal.Muted),
        )
        Column(Modifier.weight(1f)) {
            Text(title, color = Pal.Text, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            Text(desc, color = Pal.Muted, fontSize = 12.sp)
            if (status != null) Text(status, color = statusColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        if (actionLabel != null) {
            TextButton(onClick = onAction) { Text(actionLabel, color = Pal.Cyan) }
        }
    }
}
