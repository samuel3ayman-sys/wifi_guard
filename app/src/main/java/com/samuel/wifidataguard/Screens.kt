package com.samuel.wifidataguard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

enum class Status { OK, WARN, MAX, PAUSED }

fun statusOf(usedMB: Double, s: AppSettings): Status = when {
    !s.monitoring -> Status.PAUSED
    usedMB >= s.maxMB -> Status.MAX
    usedMB >= s.warnMB -> Status.WARN
    else -> Status.OK
}

fun statusColor(st: Status): Color = when (st) {
    Status.OK -> Pal.Cyan
    Status.WARN -> Pal.Amber
    Status.MAX -> Pal.Red
    Status.PAUSED -> Pal.Muted
}

fun statusLabel(st: Status): String = when (st) {
    Status.OK -> "Within limits"
    Status.WARN -> "Warning level"
    Status.MAX -> "Limit reached"
    Status.PAUSED -> "Monitoring paused"
}

// ------------------------------------------------------------------ shared pieces

@Composable
private fun Page(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
private fun SectionCard(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Pal.Card),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun H1(text: String, sub: String? = null) {
    Column {
        Text(text, color = Pal.Text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        if (sub != null) Text(sub, color = Pal.Muted, fontSize = 14.sp)
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) Pal.Text else Pal.Muted, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Pal.Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Pal.Bg,
                checkedTrackColor = Pal.Cyan,
                uncheckedThumbColor = Pal.Muted,
                uncheckedTrackColor = Pal.Track,
                uncheckedBorderColor = Pal.Track,
            ),
        )
    }
}

// ------------------------------------------------------------------ dashboard

@Composable
fun DashboardScreen() {
    val ctx = LocalContext.current
    val s by Store.settings.collectAsState()
    val u by Store.usage.collectAsState()

    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    // refresh the counter every time the app comes to the foreground
    LaunchedEffect(tick) {
        withContext(Dispatchers.Default) {
            if (Store.settings.value.monitoring) UsageEngine.tick(ctx.applicationContext)
        }
    }
    val missing = remember(tick) { Permissions.all(ctx).filter { !it.granted } }

    val usedMB = u.bytes / 1048576.0
    val status = statusOf(usedMB, s)
    var confirmReset by remember { mutableStateOf(false) }

    Page {
        H1("Wi-Fi Data Guard", LocalDate.now().toString())

        SectionCard {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                UsageRing(usedMB, s, status)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(statusColor(status).copy(alpha = 0.16f))
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(statusLabel(status), color = statusColor(status), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Used", formatMB(usedMB), Modifier.weight(1f))
            StatTile("Left", formatMB((s.maxMB - usedMB).coerceAtLeast(0.0)), Modifier.weight(1f))
            StatTile("Warn at", formatMB(s.warnMB.toDouble()), Modifier.weight(1f))
        }

        if (missing.isNotEmpty()) {
            SectionCard {
                Text("Setup needed", color = Pal.Amber, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Alerts may not appear over other apps until these are allowed.",
                    color = Pal.Muted, fontSize = 13.sp,
                )
                missing.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.title, color = Pal.Text, fontWeight = FontWeight.Medium)
                            Text(p.desc, color = Pal.Muted, fontSize = 12.sp)
                        }
                        TextButton(onClick = { p.fix(ctx) }) { Text("Fix", color = Pal.Cyan) }
                    }
                }
            }
        }

        SectionCard {
            ToggleRow(
                title = "Background monitoring",
                subtitle = if (s.monitoring) "Running, checks every 15 seconds, even in other apps" else "Paused, nothing is counted",
                checked = s.monitoring,
                onChange = { on ->
                    Store.updateSettings { it.copy(monitoring = on) }
                    if (on) MonitorService.start(ctx) else MonitorService.stop(ctx)
                },
            )
        }

        SectionCard {
            Text("Last 7 days", color = Pal.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            WeekChart(u, s)
        }

        OutlinedButton(
            onClick = { confirmReset = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Pal.Muted),
        ) { Text("Reset today's counter") }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset today's counter?") },
            text = { Text("Today's usage goes back to 0 and alerts can fire again. Past days are kept.") },
            confirmButton = {
                TextButton(onClick = { Store.resetToday(); confirmReset = false }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Pal.Card),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(label, color = Pal.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            Text(value, color = Pal.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun UsageRing(usedMB: Double, s: AppSettings, status: Status) {
    val frac = (usedMB / s.maxMB).coerceIn(0.0, 1.0).toFloat()
    val animated by animateFloatAsState(frac, label = "ring")
    val color = statusColor(status)
    val warnFrac = (s.warnMB.toFloat() / s.maxMB).coerceIn(0f, 1f)

    Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 18.dp.toPx()
            val topLeft = Offset(stroke, stroke)
            val arcSize = Size(size.width - stroke * 2, size.height - stroke * 2)
            drawArc(
                color = Pal.Track, startAngle = 135f, sweepAngle = 270f, useCenter = false,
                topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
            )
            if (animated > 0.001f) {
                drawArc(
                    color = color, startAngle = 135f, sweepAngle = 270f * animated, useCenter = false,
                    topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            // warning marker
            val angle = Math.toRadians((135f + 270f * warnFrac).toDouble())
            val cx = size.width / 2
            val cy = size.height / 2
            val r = arcSize.width / 2
            val inner = r - stroke * 0.8f
            val outer = r + stroke * 0.8f
            drawLine(
                color = Pal.Amber,
                start = Offset(cx + (inner * cos(angle)).toFloat(), cy + (inner * sin(angle)).toFloat()),
                end = Offset(cx + (outer * cos(angle)).toFloat(), cy + (outer * sin(angle)).toFloat()),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatMB(usedMB), color = Pal.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text("of ${formatMB(s.maxMB.toDouble())}", color = Pal.Muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun WeekChart(u: UsageState, s: AppSettings) {
    val days = (u.history + (u.day to u.bytes)).filter { it.first.isNotEmpty() }.takeLast(7)
    val peak = maxOf(
        days.maxOfOrNull { it.second.toDouble() } ?: 0.0,
        s.maxMB * 1048576.0,
    )
    Row(
        Modifier
            .fillMaxWidth()
            .height(130.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        days.forEach { (d, b) ->
            val mb = b / 1048576.0
            val color = when {
                mb >= s.maxMB -> Pal.Red
                mb >= s.warnMB -> Pal.Amber
                else -> Pal.Cyan
            }
            val h = (100f * (b / peak).toFloat()).dp.coerceAtLeast(4.dp)
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Box(
                    Modifier
                        .width(20.dp)
                        .height(h)
                        .clip(RoundedCornerShape(6.dp))
                        .background(color)
                )
                Spacer(Modifier.height(6.dp))
                Text(dayLabel(d), color = Pal.Muted, fontSize = 11.sp)
            }
        }
    }
}

private fun dayLabel(d: String): String = try {
    LocalDate.parse(d).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())
} catch (_: Exception) {
    "?"
}

// ------------------------------------------------------------------ limits

@Composable
fun LimitsScreen() {
    val s by Store.settings.collectAsState()
    val u by Store.usage.collectAsState()
    var warnText by remember { mutableStateOf(s.warnMB.toString()) }
    var maxText by remember { mutableStateOf(s.maxMB.toString()) }

    // keep the text boxes in sync when the stored values change (e.g. presets)
    LaunchedEffect(s.warnMB) { if (warnText.toIntOrNull() != s.warnMB) warnText = s.warnMB.toString() }
    LaunchedEffect(s.maxMB) { if (maxText.toIntOrNull() != s.maxMB) maxText = s.maxMB.toString() }

    val w = warnText.toIntOrNull()
    val m = maxText.toIntOrNull()
    val warnErr = if (w == null || w < 1) "Enter a number of at least 1" else null
    val maxErr = when {
        m == null -> "Enter a number"
        w != null && m <= w -> "Must be greater than the warning limit"
        m > 1_000_000 -> "Too large"
        else -> null
    }

    // saves immediately, so every part of the app uses the new numbers at once
    fun commit(newWarn: String, newMax: String) {
        val nw = newWarn.toIntOrNull()
        val nm = newMax.toIntOrNull()
        if (nw != null && nm != null && nw >= 1 && nm > nw && nm <= 1_000_000) {
            Store.updateSettings { it.copy(warnMB = nw, maxMB = nm) }
        }
    }

    Page {
        H1("Limits", "Daily Wi-Fi data. Saved automatically and applied immediately.")

        SectionCard {
            LimitEditor(
                label = "Warning limit",
                color = Pal.Amber,
                text = warnText,
                error = warnErr,
                onText = { warnText = it.filter(Char::isDigit).take(7); commit(warnText, maxText) },
                onStep = { d ->
                    val v = ((warnText.toIntOrNull() ?: s.warnMB) + d).coerceAtLeast(1)
                    warnText = v.toString(); commit(warnText, maxText)
                },
            )
            HorizontalDivider(color = Pal.Track)
            LimitEditor(
                label = "Maximum limit",
                color = Pal.Red,
                text = maxText,
                error = maxErr,
                onText = { maxText = it.filter(Char::isDigit).take(7); commit(warnText, maxText) },
                onStep = { d ->
                    val v = ((maxText.toIntOrNull() ?: s.maxMB) + d).coerceAtLeast(2)
                    maxText = v.toString(); commit(warnText, maxText)
                },
            )
        }

        SectionCard {
            Text("Quick presets", color = Pal.Text, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(500 to 1000, 1024 to 2048, 2048 to 3072).forEach { (a, b) ->
                    AssistChip(
                        onClick = {
                            warnText = a.toString(); maxText = b.toString()
                            Store.updateSettings { it.copy(warnMB = a, maxMB = b) }
                        },
                        label = { Text("${formatMB(a.toDouble())} / ${formatMB(b.toDouble())}", fontSize = 12.sp) },
                        colors = AssistChipDefaults.assistChipColors(labelColor = Pal.Text),
                    )
                }
            }
        }

        SectionCard {
            Text("Currently active", color = Pal.Muted, fontSize = 13.sp)
            Text(
                "Warning at ${formatMB(s.warnMB.toDouble())}  \u2022  Limit ${formatMB(s.maxMB.toDouble())}",
                color = Pal.Text, fontWeight = FontWeight.SemiBold,
            )
            Text("Used today: ${formatBytes(u.bytes)}", color = Pal.Muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun LimitEditor(
    label: String,
    color: Color,
    text: String,
    error: String?,
    onText: (String) -> Unit,
    onStep: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = color, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onStep(-50) },
                modifier = Modifier.size(56.dp),
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text("\u2212", fontSize = 24.sp, color = Pal.Text) }

            OutlinedTextField(
                value = text,
                onValueChange = onText,
                modifier = Modifier.weight(1f),
                singleLine = true,
                isError = error != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                suffix = { Text("MB", color = Pal.Muted) },
                supportingText = {
                    val n = text.toIntOrNull()
                    Text(error ?: if (n != null) "\u2248 ${formatMB(n.toDouble())}" else "")
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Pal.Text,
                    unfocusedTextColor = Pal.Text,
                    focusedBorderColor = color,
                    unfocusedBorderColor = Pal.Track,
                    cursorColor = color,
                ),
            )

            OutlinedButton(
                onClick = { onStep(50) },
                modifier = Modifier.size(56.dp),
                contentPadding = PaddingValues(0.dp),
                shape = RoundedCornerShape(14.dp),
            ) { Text("+", fontSize = 24.sp, color = Pal.Text) }
        }
    }
}

// ------------------------------------------------------------------ action

@Composable
fun ActionScreen() {
    val ctx = LocalContext.current
    val s by Store.settings.collectAsState()

    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val perms = remember(tick) { Permissions.all(ctx) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri: Uri? = r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            Store.updateSettings { it.copy(soundUri = uri?.toString() ?: "") }
        }
    }

    Page {
        H1("Action", "What happens when a limit is reached.")

        SectionCard {
            ToggleRow(
                title = "Pop-up window",
                subtitle = "Show the alert on top of whatever app you are using",
                checked = s.popupEnabled,
                onChange = { v -> Store.updateSettings { it.copy(popupEnabled = v) } },
            )
            HorizontalDivider(color = Pal.Track)
            ToggleRow(
                title = "Open Wi-Fi settings at the limit",
                subtitle = "Opens the Wi-Fi panel so you can switch Wi-Fi off in one tap",
                checked = s.autoOpenWifi,
                onChange = { v -> Store.updateSettings { it.copy(autoOpenWifi = v) } },
            )
            HorizontalDivider(color = Pal.Track)
            ToggleRow(
                title = "Play sound",
                subtitle = "Off = notification only",
                checked = s.soundEnabled,
                onChange = { v -> Store.updateSettings { it.copy(soundEnabled = v) } },
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Alert sound", color = if (s.soundEnabled) Pal.Text else Pal.Muted, fontWeight = FontWeight.Medium)
                    Text(soundTitle(ctx, s.soundUri), color = Pal.Muted, fontSize = 13.sp)
                }
                TextButton(
                    enabled = s.soundEnabled,
                    onClick = {
                        val existing: Uri? = when (s.soundUri) {
                            null -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                            "" -> null
                            else -> Uri.parse(s.soundUri)
                        }
                        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alert sound")
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, existing)
                        }
                        picker.launch(i)
                    },
                ) { Text("Change", color = if (s.soundEnabled) Pal.Cyan else Pal.Muted) }
            }
        }

        SectionCard {
            Text("Good to know", color = Pal.Text, fontWeight = FontWeight.Bold)
            Text(
                "Android does not let apps switch Wi-Fi off by themselves. At the limit the app opens the Wi-Fi panel on top of your current app, and you turn it off with one tap. If Wi-Fi is still on, the alert repeats every 10 minutes.",
                color = Pal.Muted, fontSize = 13.sp,
            )
        }

        SectionCard {
            Text("Permissions", color = Pal.Text, fontWeight = FontWeight.Bold)
            perms.forEach { p ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (p.granted) Pal.Green else Pal.Amber)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.title, color = Pal.Text, fontWeight = FontWeight.Medium)
                        Text(p.desc, color = Pal.Muted, fontSize = 12.sp)
                    }
                    if (!p.granted) TextButton(onClick = { p.fix(ctx) }) { Text("Fix", color = Pal.Cyan) }
                    else Text("OK", color = Pal.Green, fontSize = 13.sp)
                }
            }
        }
    }
}

private fun soundTitle(ctx: Context, uriStr: String?): String = when {
    uriStr == null -> "Default notification sound"
    uriStr.isEmpty() -> "Silent"
    else -> try {
        RingtoneManager.getRingtone(ctx, Uri.parse(uriStr))?.getTitle(ctx) ?: "Custom sound"
    } catch (_: Exception) {
        "Custom sound"
    }
}
